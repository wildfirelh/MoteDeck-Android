package dev.motedeck.remote;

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
    public RemoteReader() {}

    @Override public synchronized void monitor(String descriptor,IRemoteListener listener,int learned) {
        stop();
        if (listener==null || descriptor==null || !descriptor.matches("[0-9a-fA-F]{40}")) return;
        Session session=new Session(descriptor,listener,learned);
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
    @Override public void destroy() { stop(); System.exit(0); }

    private static final class Session extends Thread implements IBinder.DeathRecipient {
        final String descriptor;
        final IRemoteListener listener;
        final int learned;
        private int probeToken;
        private long probeUntil;
        private volatile boolean closed;
        private Process child;

        Session(String descriptor,IRemoteListener listener,int learned) {
            super("ChromecastKeys");
            this.descriptor=descriptor;
            this.listener=listener;
            this.learned=VoiceSignal.valid(learned)?learned:0;
        }

        synchronized void probe(int token) {
            probeToken=token;
            probeUntil=SystemClock.uptimeMillis()+8000;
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

        private String findNode() throws IOException {
            try (BufferedReader in=startProcess("/system/bin/dumpsys","-t","4","input")) {
                return BluetoothNode.resolve(in,descriptor);
            } finally { finishProcess(); }
        }

        private boolean stillSelected(String path) throws IOException {
            // A reconnect can recycle an event number. Check the descriptor a second
            // time with the reader running, before accepting anything from the pipe.
            Process verify=new ProcessBuilder("/system/bin/dumpsys","-t","4","input").start();
            try (BufferedReader dump=new BufferedReader(new InputStreamReader(
                    verify.getInputStream(),StandardCharsets.UTF_8))) {
                return path.equals(BluetoothNode.resolve(dump,descriptor)) && !closed && child.isAlive();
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
                String path=findNode();
                if (path==null || closed) return;
                status=CLOSED;
                try (BufferedReader events=startProcess("/system/bin/getevent","-t",path)) {
                    if (!stillSelected(path)) return;
                    ConsumerDecoder decoder=new ConsumerDecoder(this::key,this::cancelKeys,learned,this::candidate);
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
