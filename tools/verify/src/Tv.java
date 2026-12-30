import com.example.boundary.Console;
import com.example.boundary.SessionServer;
import com.example.boundary.game.Match;
import com.example.boundary.scene.RemoteBat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The TV app without a screen: the real game, network and logic, drawing nothing. */
public class Tv implements Console.Screen {
    final Match m;
    final Console console;
    final SessionServer server;
    final int port;
    final List<Match.Ev> events = new ArrayList<Match.Ev>();
    volatile String lost = "", address = "";
    volatile boolean remotePlaying, running = true;
    volatile String menu = "start";
    volatile int saves;
    /** Milliseconds between frames. */
    volatile double frame = 1000 / 60.0;

    Tv(long seed, int port, int udpPort, String code) throws Exception {
        this.port = port;
        m = new Match(new Random(seed));
        console = new Console(m, new RemoteBat(), this);
        server = new SessionServer(port, udpPort, code, "Living Room TV", console);
        console.attach(server);
        if (!server.open(5)) {
            throw new IllegalStateException("port " + port + " is taken");
        }
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                double next = SessionServer.clock();
                while (running) {
                    List<Match.Ev> e = console.frame(SessionServer.clock());
                    synchronized (events) {
                        events.addAll(e);
                    }
                    next += frame;
                    double w = next - SessionServer.clock();
                    if (w > 0) {
                        Person.nap((long) w);
                    } else {
                        next = SessionServer.clock();
                    }
                }
            }
        }, "tv");
        t.setDaemon(true);
        t.start();
    }

    int count(int type) {
        synchronized (events) {
            int n = 0;
            for (Match.Ev e : events) {
                n += e.type == type ? 1 : 0;
            }
            return n;
        }
    }

    /** Waits until the condition holds; false if it never did. */
    interface Until {
        boolean yes();
    }

    static boolean wait(double seconds, Until u) {
        double end = SessionServer.clock() + seconds * 1000;
        while (SessionServer.clock() < end) {
            if (u.yes()) {
                return true;
            }
            Person.nap(15);
        }
        return u.yes();
    }

    void stop() {
        running = false;
        server.stop();
    }

    // ------------------------------------------------------------- Console.Screen
    @Override
    public boolean hasMenu() {
        return m.isPaused() || m.phase() == Match.Phase.LOBBY || m.phase() == Match.Phase.FINISHED;
    }

    @Override
    public String focused() {
        return menu;
    }

    @Override
    public void move(int d) {
    }

    @Override
    public void lost(String who) {
        lost = who;
    }

    @Override
    public void aim(boolean on, float deg, boolean loft) {
        remotePlaying = on;
    }

    @Override
    public void address(String ip) {
        address = ip;
    }

    @Override
    public void refresh() {
    }

    @Override
    public void click() {
    }

    @Override
    public void save() {
        saves++;
    }
}
