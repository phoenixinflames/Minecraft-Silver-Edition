package mcplus.e4mc;

/** A running way of exposing the local LAN port to the internet. */
public interface HostSession {
    enum State { STARTING, STARTED, UNHEALTHY, STOPPING, STOPPED }

    void startAsync();

    void stop();

    State state();

    /** Address friends type into Direct Connect, or null while starting. */
    String address();
}
