package bridge;

public class ContextLeaseTest {
    static class Fake implements ContextLease.Driver {
        long current = 7; Object caps = "old"; boolean destroyed, fail;
        public long currentContext() { return current; }
        public Object currentCapabilities() { return caps; }
        public long createHiddenContext() { return 8; }
        public void makeCurrent(long w) { current = w; }
        public Object createCapabilities() { if (fail) throw new IllegalStateException("fail"); caps = "new"; return caps; }
        public void setCapabilities(Object c) { caps = c; }
        public void destroyWindow(long w) { if (w != 8) throw new AssertionError(); destroyed = true; }
    }
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        Fake f = new Fake(); ContextLease lease = ContextLease.open(f);
        check(f.current == 8 && f.caps.equals("new"));
        java.util.concurrent.atomic.AtomicBoolean rejected = new java.util.concurrent.atomic.AtomicBoolean();
        Thread other = new Thread(() -> { try { lease.close(); } catch (IllegalStateException expected) { rejected.set(true); } });
        other.start(); other.join();
        check(rejected.get() && !f.destroyed && f.current == 8);
        lease.close(); lease.close(); check(f.current == 7 && f.caps.equals("old") && f.destroyed);
        Fake failed = new Fake(); failed.fail = true;
        try { ContextLease.open(failed); throw new AssertionError(); } catch (IllegalStateException expected) {}
        check(failed.current == 7 && failed.caps.equals("old") && failed.destroyed);
        Fake switched = new Fake(); ContextLease s = ContextLease.open(switched); switched.current = 99;
        try { s.close(); throw new AssertionError(); } catch (IllegalStateException expected) {}
        check(!switched.destroyed && switched.current == 99);
        switched.current = 8; s.close();
        System.out.println("Context lifecycle tests passed");
    }
}
