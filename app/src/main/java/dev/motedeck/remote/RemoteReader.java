package dev.motedeck.remote;

import android.content.Context;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.SystemClock;
import java.io.*;
import java.nio.charset.StandardCharsets;

/**
 * Shizuku UserService. No shell expression, caller-supplied path or general command interface.
 * Only a Bluetooth remote already selected by descriptor can provide the three allowed keys.
 */
public final class RemoteReader extends IRemoteReader.Stub {
    static final int READY=1, NOT_FOUND=2, CLOSED=3;
    private Session current;
    private final Context context;
    public RemoteReader() { this(null); }
    public RemoteReader(Context context) { this.context=context; }

    @Override public synchronized void monitor(String descriptor,IRemoteListener listener,int learned) {
        stop();
        if (listener==null || descriptor==null || !descriptor.matches("[0-9a-fA-F]{40}")) return;
        Session session=new Session(context,descriptor,listener,learned);
        current=session;
        try {
            listener.asBinder().linkToDeath(session,0);
            session.start();
        } catch (RemoteException gone) { current=null; }
    }
    @Override public synchronized void stop() {
        if (current!=null) current.closeSession();
        current=null;
    }
    @Override public synchronized void probe(int token) {
        if (current!=null) current.probe(token);
    }
    @Override public synchronized void voiceChannel(int generation) {
        if (current!=null) current.voiceChannel(generation);
    }
    @Override public void destroy() { stop(); System.exit(0); }

    private static final class Session extends Thread implements IBinder.DeathRecipient {
        final String descriptor;
        final Context context;
        private BluetoothVoice voice;
        private String address;
        private volatile boolean ready;
        final IRemoteListener listener;
        final int learned;
        private int probeToken;
        private long probeUntil;
        private volatile boolean closed;
        private Process child;

        Session(Context context,String descriptor,IRemoteListener listener,int learned) {
            super("ChromecastKeys");
            this.context=context;
            this.descriptor=descriptor;
            this.listener=listener;
            this.learned=VoiceSignal.valid(learned)?learned:0;
        }

        synchronized void probe(int token) {
            probeToken=token;
            probeUntil=SystemClock.uptimeMillis()+8000;
        }

        synchronized void voiceChannel(int generation) {
            if (voice!=null) voice.close();
            voice=null;
            if (generation==0 || closed || !ready) return;
            voice=new BluetoothVoice(event->{
                try { if (!closed) listener.voice(generation,event); }
                catch (RemoteException gone) { closeSession(); }
            });
            voice.start(context,address);
        }

        private synchronized void candidate(int signal) {
            if (closed || probeToken==0 || SystemClock.uptimeMillis()>probeUntil) return;
            if (signal!=-1 && !VoiceSignal.valid(signal)) return;
            int token=probeToken;
            probeToken=0;
            try { listener.candidate(token,signal); }
            catch (RemoteException gone) { closeSession(); }
        }

        @Override public void binderDied() { closeSession(); }
        synchronized void closeSession() {
            if (closed) return;
            closed=true;
            voiceChannel(0);
            if (child!=null) child.destroy();
            listener.asBinder().unlinkToDeath(this,0);
        }

        private synchronized BufferedReader startProcess(String... args) throws IOException {
            if (closed) throw new IOException();
            child=new ProcessBuilder(args).redirectErrorStream(true).start();
            return new BufferedReader(new InputStreamReader(child.getInputStream(),StandardCharsets.UTF_8));
        }

        private synchronized void finishProcess() {
            if (child!=null) child.destroy();
            child=null;
        }

        private BluetoothNode.Target findNode() throws IOException {
            try (BufferedReader in=startProcess("/system/bin/dumpsys","-t","4","input")) {
                return BluetoothNode.target(in,descriptor);
            } finally { finishProcess(); }
        }

        private boolean stillSelected(BluetoothNode.Target target) throws IOException {
            // A reconnect can recycle an event number. Check the descriptor a second
            // time with the reader running, before accepting anything from the pipe.
            Process verify=new ProcessBuilder("/system/bin/dumpsys","-t","4","input").start();
            try (BufferedReader dump=new BufferedReader(new InputStreamReader(
                    verify.getInputStream(),StandardCharsets.UTF_8))) {
                BluetoothNode.Target check=BluetoothNode.target(dump,descriptor);
                if (check==null || !target.path.equals(check.path) || closed || !child.isAlive()) return false;
                if (target.address!=null && target.address.equals(check.address)) address=target.address;
                return true;
            } finally { verify.destroy(); }
        }

        private void key(int code,boolean down) {
            try { if (!closed) listener.key(code,down); }
            catch (RemoteException e) { closeSession(); }
        }

        private void cancelKeys() {
            try { if (!closed) listener.cancel(); }
            catch (RemoteException e) { closeSession(); }
        }

        @Override public void run() {
            int status=NOT_FOUND;
            try {
                BluetoothNode.Target target=findNode();
                if (target==null || closed) return;
                status=CLOSED;
                try (BufferedReader events=startProcess("/system/bin/getevent","-t",target.path)) {
                    if (!stillSelected(target)) return;
                    ConsumerDecoder decoder=new ConsumerDecoder(this::key,this::cancelKeys,learned,this::candidate);
                    ready=true;
                    if (!closed) listener.state(READY);
                    String line;
                    while (!closed && (line=events.readLine())!=null) decoder.accept(line);
                }
            } catch (IOException | RemoteException | RuntimeException ignored) {
                // Do not include raw events, device metadata or exception details in logs.
            } finally {
                finishProcess();
                try { if (!closed) listener.state(status); } catch (RemoteException ignored) {}
                closeSession();
            }
        }
    }
}
