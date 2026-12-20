/*
 * Ported from e4mc Retro (https://github.com/xhyrom/e4mc-retro), Apache-2.0,
 * itself based on e4mc by Skye (MIT License, Copyright (c) 2024 Skye).
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND.
 *
 * Changes for this fork: integrated directly into the game (no mixins), uses
 * un-relocated Netty (1.6.4 ships no Netty), plain properties config, messages
 * routed through E4mc so they are shown on the main game thread.
 */
package mcplus.e4mc;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.ChannelInputShutdownReadComplete;
import io.netty.channel.socket.nio.NioDatagramChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.ByteToMessageCodec;
import io.netty.handler.ssl.util.InsecureTrustManagerFactory;
import io.netty.incubator.codec.quic.QuicChannel;
import io.netty.incubator.codec.quic.QuicClientCodecBuilder;
import io.netty.incubator.codec.quic.QuicSslContext;
import io.netty.incubator.codec.quic.QuicSslContextBuilder;
import io.netty.incubator.codec.quic.QuicStreamChannel;
import io.netty.incubator.codec.quic.QuicStreamType;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.TrustManagerFactory;

public class QuiclimeSession implements HostSession {

    private static final Gson gson = new Gson();

    interface ControlMessage {}

    static class RequestDomainAssignment implements ControlMessage {
        String kind = "request_domain_assignment";
    }

    static class DomainAssignmentComplete implements ControlMessage {
        String kind = "domain_assignment_complete";
        String domain;
    }

    static class RequestMessageBroadcast implements ControlMessage {
        String kind = "request_message_broadcast";
        String message;
    }

    private static class ControlMessageCodec extends ByteToMessageCodec<ControlMessage> {
        @Override
        protected void encode(ChannelHandlerContext ctx, ControlMessage msg, ByteBuf out) {
            byte[] json = gson.toJson(msg).getBytes(StandardCharsets.UTF_8);
            out.writeByte(json.length);
            out.writeBytes(json);
        }

        @Override
        protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
            int size = in.getUnsignedByte(in.readerIndex());
            if (in.readableBytes() >= size + 1) {
                in.skipBytes(1);
                byte[] buf = new byte[size];
                in.readBytes(buf);
                String raw = new String(buf, StandardCharsets.UTF_8);
                JsonObject json = new com.google.gson.JsonParser().parse(raw).getAsJsonObject();
                if (json == null || !json.has("kind")) {
                    E4mc.log("ignoring unknown control message: " + raw);
                    return;
                }
                String kind = json.get("kind").getAsString();
                if ("domain_assignment_complete".equals(kind)) {
                    out.add(gson.fromJson(json, DomainAssignmentComplete.class));
                } else if ("request_message_broadcast".equals(kind)) {
                    out.add(gson.fromJson(json, RequestMessageBroadcast.class));
                } else {
                    E4mc.log("ignoring control message kind " + kind + ": " + raw);
                }
            }
        }
    }

    private volatile boolean failedOnce;

    private void fail(Throwable cause) {
        E4mc.log("error: " + cause);
        if (cause != null) {
            cause.printStackTrace();
        }
        boolean wasStarted = this.state == State.STARTED;
        this.state = State.UNHEALTHY;
        if (failedOnce) {
            return; // report each session's failure once
        }
        failedOnce = true;
        E4mc.onSessionFailed(this, wasStarted);
    }

    private class ToMinecraftHandler extends ChannelInboundHandlerAdapter {
        final QuicStreamChannel toQuiclime;

        ToMinecraftHandler(QuicStreamChannel channel) {
            this.toQuiclime = channel;
        }

        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            ctx.read();
        }

        @Override
        public void channelRead(final ChannelHandlerContext ctx, Object msg) {
            toQuiclime.writeAndFlush(msg).addListener(it -> {
                if (it.isSuccess()) {
                    ctx.channel().read();
                } else {
                    E4mc.log("relay write failed: " + it.cause());
                    toQuiclime.close();
                }
            });
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            if (toQuiclime.isActive()) {
                toQuiclime.writeAndFlush(Unpooled.EMPTY_BUFFER).addListener(ChannelFutureListener.CLOSE);
            }
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            E4mc.log("player connection error: " + cause);
            this.channelInactive(ctx);
        }
    }

    private class ToQuiclimeHandler extends ChannelInboundHandlerAdapter {
        Channel toMinecraft;
        /** The start of the stream, until we know whether it opens with a newer-Minecraft handshake (E4mc.preface). */
        ByteBuf head;
        boolean checked;

        /** The stream's start without the handshake, or null while more is needed. */
        private ByteBuf skipHandshake(ByteBuf in) {
            head = head == null ? in : Unpooled.wrappedBuffer(head, in);
            int n = head.readableBytes();
            int first = head.getUnsignedByte(head.readerIndex());
            if (first == 0x02 || first == 0xFE) { // a 1.6.4 login or server list ping: as it is
                checked = true;
                return head;
            }
            int len = 0, i = 0;
            while (true) {
                if (i >= n || i >= 3) {
                    if (i >= 3) {
                        checked = true; // not a handshake
                        return head;
                    }
                    return null;
                }
                int b = head.getUnsignedByte(head.readerIndex() + i);
                len |= (b & 0x7F) << 7 * i++;
                if ((b & 0x80) == 0) {
                    break;
                }
            }
            if (n < i + 1) {
                return null;
            }
            if (head.getUnsignedByte(head.readerIndex() + i) != 0) {
                checked = true;
                return head;
            }
            if (n < i + len) {
                return null;
            }
            checked = true;
            head.skipBytes(i + len);
            return head;
        }

        @Override
        public void channelActive(final ChannelHandlerContext ctx) {
            ChannelFuture fut = new Bootstrap()
                .group(group)
                .channel(NioSocketChannel.class)
                .handler(new ToMinecraftHandler((QuicStreamChannel) ctx.channel()))
                .option(ChannelOption.AUTO_READ, false)
                .option(ChannelOption.TCP_NODELAY, true)
                .connect("127.0.0.1", E4mc.localPort);
            toMinecraft = fut.channel();
            fut.addListener(it -> {
                if (it.isSuccess()) {
                    ctx.channel().read();
                } else {
                    E4mc.log("could not reach local game: " + it.cause());
                    ctx.channel().close();
                }
            });
        }

        @Override
        public void channelRead(final ChannelHandlerContext ctx, Object msg) {
            if (!checked && msg instanceof ByteBuf) {
                ByteBuf rest = skipHandshake((ByteBuf) msg);
                if (rest == null) {
                    ctx.channel().read(); // wait for the rest of the handshake
                    return;
                }
                head = null;
                if (!rest.isReadable()) {
                    rest.release();
                    ctx.channel().read();
                    return;
                }
                msg = rest;
            }
            if (toMinecraft.isActive()) {
                toMinecraft.writeAndFlush(msg).addListener(it -> {
                    if (it.isSuccess()) {
                        ctx.channel().read();
                    } else {
                        E4mc.log("local write failed: " + it.cause());
                        ((ChannelFuture) it).channel().close();
                    }
                });
            }
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            if (toMinecraft != null && toMinecraft.isActive()) {
                toMinecraft.writeAndFlush(Unpooled.EMPTY_BUFFER).addListener(ChannelFutureListener.CLOSE);
            }
        }

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
            if (evt == ChannelInputShutdownReadComplete.INSTANCE) {
                this.channelInactive(ctx);
            }
            super.userEventTriggered(ctx, evt);
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            E4mc.log("relay stream error: " + cause);
            this.channelInactive(ctx);
        }
    }

    public volatile State state = State.STARTING;
    public volatile String domain;

    @Override
    public State state() {
        return state;
    }

    @Override
    public String address() {
        return domain;
    }

    private static class BrokerResponse {
        String id;
        String host;
        int port;
    }

    private final NioEventLoopGroup group = new NioEventLoopGroup(2);
    private NioDatagramChannel datagramChannel;
    private QuicChannel quicChannel;

    public void startAsync() {
        Thread thread = new Thread(this::start, "e4mc-init");
        thread.setDaemon(true);
        thread.start();
    }

    private static HttpURLConnection open(URL url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "e4mc-retro (Minecraft 1.6.4)");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        return conn;
    }

    final String brokerUrl;
    

    public QuiclimeSession(String brokerUrl) {
        this.brokerUrl = brokerUrl;
    }

    private BrokerResponse getRelay() throws Exception {
        if (!E4mc.config.useBroker && !E4mc.MAIN_BROKER.equals(brokerUrl)) {
            BrokerResponse resp = new BrokerResponse();
            resp.id = "custom";
            resp.host = E4mc.config.relayHost;
            resp.port = E4mc.config.relayPort;
            return resp;
        }
        URL url = new URL(this.brokerUrl);
        HttpURLConnection conn = open(url);
        if (conn instanceof HttpsURLConnection) {
            try {
                conn.connect();
            } catch (SSLException e) {
                // Old Java 8 builds may lack the relay's CA; fall back to the bundled certificate.
                E4mc.log("system TLS validation failed, using bundled certificate");
                SSLContext sc = SSLContext.getInstance("TLS");
                sc.init(null, bundledTrust(), new SecureRandom());
                conn = open(url);
                ((HttpsURLConnection) conn).setSSLSocketFactory(sc.getSocketFactory());
                conn.connect();
            }
        }
        int status = conn.getResponseCode();
        InputStream in = status == 200 ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder body = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                body.append(line);
            }
        }
        if (status != 200) {
            throw new RuntimeException("broker HTTP " + status + ": " + body);
        }
        return gson.fromJson(body.toString(), BrokerResponse.class);
    }

    private static javax.net.ssl.TrustManager[] bundledTrust() throws Exception {
        try (InputStream certIn = QuiclimeSession.class.getResourceAsStream("/mcplus/e4mc_broker.cert")) {
            Certificate ca = CertificateFactory.getInstance("X.509").generateCertificate(certIn);
            KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
            ks.load(null, null);
            ks.setCertificateEntry("ca", ca);
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(ks);
            return tmf.getTrustManagers();
        }
    }

    private void start() {
        try {
            final BrokerResponse relay = getRelay();
            E4mc.log("using relay " + relay.id + " (" + relay.host + ":" + relay.port + ")");

            // The relay is authenticated by the broker lookup; the QUIC hop itself uses the
            // same trust settings as upstream e4mc.
            final QuicSslContext context = QuicSslContextBuilder.forClient()
                .trustManager(InsecureTrustManagerFactory.INSTANCE)
                .applicationProtocols("quiclime")
                .build();

            ChannelHandler codec = new QuicClientCodecBuilder()
                .sslContext(context)
                .sslEngineProvider(it -> context.newEngine(it.alloc(), relay.host, relay.port))
                .initialMaxStreamsBidirectional(512)
                .maxIdleTimeout(60, TimeUnit.SECONDS) // was 10: a short drop of the internet ended the hosting
                .initialMaxData(4611686018427387903L)
                .initialMaxStreamDataBidirectionalRemote(1250000)
                .initialMaxStreamDataBidirectionalLocal(1250000)
                .initialMaxStreamDataUnidirectional(1250000)
                .build();

            final InetSocketAddress relayAddr = new InetSocketAddress(InetAddress.getByName(relay.host), relay.port);

            new Bootstrap().group(group).channel(NioDatagramChannel.class).handler(codec).bind(0).addListener(bindFuture -> {
                if (!bindFuture.isSuccess()) {
                    fail(bindFuture.cause());
                    return;
                }
                datagramChannel = (NioDatagramChannel) ((ChannelFuture) bindFuture).channel();
                QuicChannel.newBootstrap(datagramChannel)
                    .streamHandler(new ChannelInitializer<QuicStreamChannel>() {
                        @Override
                        protected void initChannel(QuicStreamChannel channel) {
                            channel.pipeline().addLast(new ToQuiclimeHandler());
                        }
                    })
                    .handler(new ChannelInboundHandlerAdapter() {
                        @Override
                        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                            fail(cause);
                        }

                        @Override
                        public void channelInactive(ChannelHandlerContext ctx) throws Exception {
                            super.channelInactive(ctx);
                            if (state == State.STARTED) {
                                fail(new java.io.IOException("relay closed the connection"));
                            }
                            state = State.STOPPED;
                        }
                    })
                    .streamOption(ChannelOption.AUTO_READ, false)
                    .remoteAddress(relayAddr)
                    .connect()
                    .addListener(quicFuture -> {
                        if (!quicFuture.isSuccess()) {
                            fail(quicFuture.cause());
                            return;
                        }
                        quicChannel = (QuicChannel) quicFuture.get();
                        quicChannel.createStream(QuicStreamType.BIDIRECTIONAL, new ChannelInitializer<QuicStreamChannel>() {
                            @Override
                            protected void initChannel(QuicStreamChannel ch) {
                                ch.pipeline().addLast(new ControlMessageCodec(), new SimpleChannelInboundHandler<ControlMessage>() {
                                    @Override
                                    protected void channelRead0(ChannelHandlerContext ctx, ControlMessage msg) {
                                        if (msg instanceof DomainAssignmentComplete) {
                                            state = State.STARTED;
                                            domain = ((DomainAssignmentComplete) msg).domain;
                                            E4mc.onAddressReady(QuiclimeSession.this, domain, E4mc.MAIN_BROKER.equals(brokerUrl));
                                        } else if (msg instanceof RequestMessageBroadcast) {
                                            E4mc.chat(((RequestMessageBroadcast) msg).message);
                                        }
                                    }
                                });
                            }
                        }).addListener(streamFuture -> {
                            if (!streamFuture.isSuccess()) {
                                fail(streamFuture.cause());
                                return;
                            }
                            QuicStreamChannel control = (QuicStreamChannel) streamFuture.getNow();
                            control.writeAndFlush(new RequestDomainAssignment());
                            quicChannel.closeFuture().addListener(ignored -> datagramChannel.close());
                        });
                    });
            });
        } catch (Throwable e) {
            fail(e);
        }
    }

    private static void afterCloseIfPresent(Channel channel, Consumer<Boolean> callback) {
        if (channel == null) {
            callback.accept(false);
        } else {
            channel.close().addListener(it -> callback.accept(true));
        }
    }

    public void stop() {
        state = State.STOPPING;
        afterCloseIfPresent(quicChannel, a -> afterCloseIfPresent(datagramChannel, b ->
            group.shutdownGracefully(0, 2, TimeUnit.SECONDS).addListener(c -> state = State.STOPPED)));
    }
}
