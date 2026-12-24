package com.arman.musicplayer;

import static org.junit.Assert.*;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * v28.0: on 27.9 a hung recognition request left Identify on "Searching…" forever with no way to stop it.
 * A server that accepts and never answers must now end in a timeout inside the deadline, and Stop must end it at once.
 */
public class IdentifyDeadlineTest {
    ServerSocket server; final List<Socket> held = new ArrayList<>();
    String oldEndpoint; long oldDeadline;

    @Before public void up() throws Exception {
        server = new ServerSocket(0);
        Thread t = new Thread(() -> { try { while (true) held.add(server.accept()); } catch (IOException ignored) { } });
        t.setDaemon(true); t.start();
        oldEndpoint = Identify.endpoint; oldDeadline = Identify.deadlineMs;
        Identify.endpoint = "http://127.0.0.1:" + server.getLocalPort() + "/";
    }

    @After public void down() throws Exception {
        Identify.endpoint = oldEndpoint; Identify.deadlineMs = oldDeadline;
        server.close(); for (Socket s : held) s.close();
    }

    @Test public void hungServerTimesOutInsideDeadline() {
        Identify.deadlineMs = 4000;
        long t0 = System.currentTimeMillis();
        try { Identify.post(new byte[2000], ""); fail("should time out"); }
        catch (Exception e) {
            long took = System.currentTimeMillis() - t0;
            assertTrue("took " + took, took < 6000);
            assertTrue(e.toString(), e instanceof IOException);
            assertTrue(Identify.errText(e), Identify.errText(e).contains("didn't answer in time"));
        }
    }

    @Test public void stopEndsTheSearchAtOnce() throws Exception {
        Identify.deadlineMs = 30000;
        final Exception[] got = new Exception[1];
        Thread t = new Thread(() -> { try { Identify.post(new byte[2000], ""); } catch (Exception e) { got[0] = e; } });
        t.start();
        Thread.sleep(700);
        long t0 = System.currentTimeMillis();
        Identify.cancel();
        t.join(3000);
        assertFalse("still searching after Stop", t.isAlive());
        assertTrue(System.currentTimeMillis() - t0 < 2000);
        assertTrue(String.valueOf(got[0]), got[0] instanceof Identify.Cancelled);
        assertEquals("Stopped", Identify.errText(got[0]));
    }
}
