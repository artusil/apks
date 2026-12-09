package bridge;

/** Thread-confined lifecycle for an auxiliary GL context; not a graphics interop layer. */
public final class ContextLease implements AutoCloseable {
    public interface Driver {
        long currentContext();
        Object currentCapabilities();
        long createHiddenContext();
        void makeCurrent(long window);
        Object createCapabilities();
        void setCapabilities(Object capabilities);
        void destroyWindow(long window);
    }

    private final Driver driver;
    private final Thread owner;
    private final long previousWindow;
    private final Object previousCapabilities;
    private final long window;
    private boolean closed;
    private boolean detached;
    private boolean capabilitiesRestored;

    private ContextLease(Driver driver, Thread owner, long previousWindow,
                         Object previousCapabilities, long window) {
        this.driver = driver;
        this.owner = owner;
        this.previousWindow = previousWindow;
        this.previousCapabilities = previousCapabilities;
        this.window = window;
    }

    /** GLFW must already be initialized; caller controls context use and GLFW threading. */
    public static ContextLease open(Driver driver) {
        if (driver == null) throw new NullPointerException("driver");
        Thread owner = Thread.currentThread();
        long previous = driver.currentContext();
        Object capabilities = driver.currentCapabilities();
        long window = driver.createHiddenContext();
        if (window == 0) throw new IllegalStateException("Could not create auxiliary GL context");
        try {
            driver.makeCurrent(window);
            Object created = driver.createCapabilities();
            if (created == null) throw new IllegalStateException("No GL capabilities");
            return new ContextLease(driver, owner, previous, capabilities, window);
        } catch (RuntimeException | Error failure) {
            try { driver.makeCurrent(previous); } catch (RuntimeException | Error e) { failure.addSuppressed(e); }
            try { driver.setCapabilities(capabilities); } catch (RuntimeException | Error e) { failure.addSuppressed(e); }
            try {
                if (driver.currentContext() != window) driver.destroyWindow(window);
                else failure.addSuppressed(new IllegalStateException("Auxiliary context is still current; cannot safely destroy it"));
            } catch (RuntimeException | Error e) { failure.addSuppressed(e); }
            throw failure;
        }
    }

    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Context must be closed on its owner thread");
        if (closed) return;
        // Do not detach or destroy someone else's current context.
        if (driver.currentContext() != (detached ? previousWindow : window))
            throw new IllegalStateException("Unexpected current context while closing lease");
        if (!detached) {
            driver.makeCurrent(previousWindow);
            detached = true;
        }
        if (!capabilitiesRestored) {
            driver.setCapabilities(previousCapabilities);
            capabilitiesRestored = true;
        }
        driver.destroyWindow(window);
        closed = true;
    }
}
