package dev.motedeck.remote;
import dev.motedeck.remote.IRemoteListener;

interface IRemoteReader {
    void destroy() = 16777114;
    void monitor(String descriptor, IRemoteListener listener) = 1;
    void stop() = 2;
}
