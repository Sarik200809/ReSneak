package dev.resneak.gametest;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Holds every packet on the client's connection, in both directions and in order, for a fixed number of ticks.
 * Counting ticks instead of milliseconds keeps the delay the same however slowly the test machine renders.
 */
final class LatencyHandler extends ChannelDuplexHandler {
	/** 150 ms at 20 ticks per second. */
	static final int DELAY_TICKS = 3;

	private record Inbound(long due, Object message) {
	}

	private record Outbound(long due, Object message, ChannelPromise promise) {
	}

	private record EntityData(ClientboundSetEntityDataPacket packet, List<?> items) {
	}

	// The queues and the tick are only touched on the channel's event loop
	private final Queue<Inbound> inbound = new ArrayDeque<>();
	private final Queue<Outbound> outbound = new ArrayDeque<>();
	private final Queue<EntityData> received = new ConcurrentLinkedQueue<>();
	private final Channel channel;
	private ChannelHandlerContext context;
	private long tick;

	private LatencyHandler(Channel channel) {
		this.channel = channel;
	}

	static LatencyHandler install(Channel channel) {
		LatencyHandler handler = new LatencyHandler(channel);
		channel.eventLoop().submit(() -> channel.pipeline().addBefore("packet_handler", "resneak_latency", handler))
				.syncUninterruptibly();
		return handler;
	}

	@Override
	public void handlerAdded(ChannelHandlerContext ctx) {
		context = ctx;
	}

	@Override
	public void channelRead(ChannelHandlerContext ctx, Object message) {
		remember(message);
		inbound.add(new Inbound(tick + DELAY_TICKS, message));
	}

	@Override
	public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) {
		outbound.add(new Outbound(tick + DELAY_TICKS, message, promise));
	}

	/** Moves time on by one tick and lets the packets that are now due continue. */
	void advance() {
		channel.eventLoop().submit(() -> {
			tick++;
			release(tick);
		}).syncUninterruptibly();
	}

	void uninstall() {
		channel.eventLoop().submit(() -> {
			release(Long.MAX_VALUE);
			channel.pipeline().remove(this);
		}).syncUninterruptibly();
	}

	private void release(long now) {
		while (!inbound.isEmpty() && inbound.peek().due() <= now) {
			context.fireChannelRead(inbound.poll().message());
		}

		while (!outbound.isEmpty() && outbound.peek().due() <= now) {
			Outbound next = outbound.poll();
			context.write(next.message(), next.promise());
		}

		context.flush();
	}

	private void remember(Object message) {
		if (message instanceof ClientboundSetEntityDataPacket packet) {
			received.add(new EntityData(packet, new ArrayList<>(packet.packedItems())));
		} else if (message instanceof ClientboundBundlePacket bundle) {
			for (Packet<?> packet : bundle.subPackets()) {
				remember(packet);
			}
		}
	}

	int entityDataPackets() {
		return received.size();
	}

	/** Handling a packet must not change it: on a LAN host the same object goes to other players too. */
	int changedEntityDataPackets() {
		return (int) received.stream().filter(data -> !data.items().equals(data.packet().packedItems())).count();
	}
}
