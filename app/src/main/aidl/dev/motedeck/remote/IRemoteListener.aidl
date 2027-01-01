package dev.motedeck.remote;

oneway interface IRemoteListener {
    void state(int status);
    void key(int logical, boolean down);
    void cancel();
    void candidate(int token, int signal);
    void voice(int generation, int event);
}
