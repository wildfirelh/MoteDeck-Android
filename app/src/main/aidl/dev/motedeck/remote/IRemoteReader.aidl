package dev.motedeck.remote;
import dev.motedeck.remote.IRemoteListener;

interface IRemoteReader {
    void destroy() = 16777114;
    void monitor(String descriptor, IRemoteListener listener, int learned) = 1;
    void stop() = 2;
    void probe(int token) = 3;
    void voiceChannel(int generation) = 4;
}
