package net.minecraft.src;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Self-test only: a second player that joins a hosted world over a real socket and reads at a fixed speed, like
 * a friend on a slow connection. Answers keep-alives and sends a "still here" packet every tick; counts chunks.
 */
final class McplusTestBot extends NetHandler {
    final TcpConnection conn;
    volatile String closed;
    volatile boolean loggedIn;
    /** Self-test: connected, but answering nothing. */
    volatile boolean frozen;
    volatile int chunks;
    /** Where they are, once the host said, and how far they fly each tick. */
    volatile double x, y, z;
    double vx, vy;
    private volatile boolean placed;
    volatile long bytesRead;

    McplusTestBot(String name, int port, final int bytesPerSecond) throws IOException {
        Socket s = new Socket() {
            private InputStream in;

            @Override
            public synchronized InputStream getInputStream() throws IOException {
                if (this.in == null) {
                    this.in = new Throttled(super.getInputStream(), bytesPerSecond);
                }
                return this.in;
            }
        };
        s.connect(new InetSocketAddress("127.0.0.1", port), 5000);
        this.conn = new TcpConnection(Minecraft.getMinecraft().getLogAgent(), s, "Test bot", this);
        this.conn.addToSendQueue(new Packet2ClientProtocol(78, name, "127.0.0.1", port));
    }

    /** Every client tick. */
    void tick() {
        this.conn.processReadPackets();
        if (this.loggedIn && this.closed == null && !this.frozen) {
            if (this.placed && (this.vx != 0.0 || this.vy != 0.0)) {
                this.x += this.vx;
                this.y += this.vy;
                this.conn.addToSendQueue(new Packet13PlayerLookMove(this.x, this.y, this.y + 1.62, this.z, 0.0F, 0.0F, false));
            } else {
                this.conn.addToSendQueue(new Packet10Flying(true));
            }
        }
    }

    void quit() {
        if (this.closed == null) {
            this.conn.addToSendQueue(new Packet255KickDisconnect("Quitting"));
            this.conn.serverShutdown();
            this.closed = "quit";
        }
    }

    @Override
    public boolean isServerHandler() {
        return false;
    }

    @Override
    public void handleServerAuthData(Packet253ServerAuthData p) {
        this.conn.addToSendQueue(new Packet252SharedKey(CryptManager.createNewSharedKey(), p.getPublicKey(), p.getVerifyToken()));
    }

    @Override
    public void handleSharedKey(Packet252SharedKey p) {
        this.conn.addToSendQueue(new Packet205ClientCommand(0));
    }

    @Override
    public void handleLogin(Packet1Login p) {
        this.loggedIn = true;
    }

    @Override
    public void handleKeepAlive(Packet0KeepAlive p) {
        if (!this.frozen) {
            this.conn.addToSendQueue(new Packet0KeepAlive(p.randomId));
        }
    }

    @Override
    public void handleFlying(Packet10Flying p) {
        if (p.moving) {
            this.x = p.xPosition;
            this.y = p.yPosition - 1.62;
            this.z = p.zPosition;
            this.placed = true;
            this.conn.addToSendQueue(new Packet13PlayerLookMove(this.x, this.y, this.y + 1.62, this.z, 0.0F, 0.0F, false));
        }
    }

    @Override
    public void handleMapChunks(Packet56MapChunks p) {
        this.chunks += p.getNumberOfChunkInPacket();
    }

    /** Skin messages received. */
    final java.util.List<byte[]> skins = new java.util.ArrayList<byte[]>();

    /** Their achievements as the world sent them. */
    byte[] stats;

    @Override
    public void handleCustomPayload(Packet250CustomPayload p) {
        if (McplusSkins.CHANNEL.equals(p.channel)) {
            this.skins.add(p.data);
        }
        if (McplusWorldStats.CHANNEL.equals(p.channel)) {
            this.stats = p.data;
        }
    }

    @Override
    public void handleKickDisconnect(Packet255KickDisconnect p) {
        this.closed = "kicked: " + p.reason;
    }

    @Override
    public void handleErrorMessage(String reason, Object[] args) {
        if (this.closed == null) {
            this.closed = reason + (args != null && args.length > 0 ? " " + java.util.Arrays.toString(args) : "");
        }
    }

    /** Reads no faster than the given bytes per second. */
    private final class Throttled extends FilterInputStream {
        private final int rate;
        private final long start = System.nanoTime();

        Throttled(InputStream in, int rate) {
            super(in);
            this.rate = rate;
        }

        private int allowance(int want) throws IOException {
            while (true) {
                long may = (System.nanoTime() - this.start) / 1000000L * this.rate / 1000L - McplusTestBot.this.bytesRead;
                if (may > 0) {
                    return (int) Math.min(want, may);
                }
                try {
                    Thread.sleep(5L);
                } catch (InterruptedException e) {
                    // TcpConnection wakes its threads now and then: keep waiting
                }
            }
        }

        @Override
        public int read() throws IOException {
            this.allowance(1);
            int b = super.read();
            if (b >= 0) {
                McplusTestBot.this.bytesRead++;
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, this.allowance(len));
            if (n > 0) {
                McplusTestBot.this.bytesRead += n;
            }
            return n;
        }
    }
}
