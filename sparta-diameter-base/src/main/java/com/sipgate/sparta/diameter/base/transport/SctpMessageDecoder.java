package com.sipgate.sparta.diameter.base.transport;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.sctp.SctpMessage;
import io.netty.handler.codec.MessageToMessageDecoder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Inbound adapter for the SCTP transport: unwraps the Diameter payload of an
 * {@link SctpMessage} into a {@link io.netty.buffer.ByteBuf} so that the same
 * {@link DiameterMessageDecoder} as on the TCP path can parse it.
 *
 * <p>Must be placed after a
 * {@link io.netty.handler.codec.sctp.SctpMessageCompletionHandler}, which reassembles
 * fragmented SCTP messages. SCTP preserves message boundaries, so — unlike TCP — no
 * {@code LengthFieldBasedFrameDecoder} is used.</p>
 *
 * <p>Every payload protocol identifier except {@link SctpPayloadProtocolId#DTLS} is
 * treated as cleartext Diameter. RFC 6733 only makes PPID 46 a SHOULD for senders, and
 * some peers send a different value; rejecting those messages makes a working
 * association look dead. The shared {@link DiameterMessageDecoder} still parses the
 * payload and fails the connection on malformed input. PPID 47 (DTLS) is dropped with
 * a warning because DTLS/SCTP is not supported. The stream identifier and the unordered-delivery flag are logged at
 * debug level.</p>
 */
public final class SctpMessageDecoder extends MessageToMessageDecoder<SctpMessage> {

    private static final Logger LOGGER = LoggerFactory.getLogger(SctpMessageDecoder.class);

    @Override
    protected void decode(final ChannelHandlerContext ctx, final SctpMessage msg, final List<Object> out) {
        final int payloadProtocolId = msg.protocolIdentifier();
        if (payloadProtocolId == SctpPayloadProtocolId.DTLS) {
            LOGGER.warn("dropping DTLS/SCTP message on stream {} (unordered: {})",
                    msg.streamIdentifier(), msg.isUnordered());
            return;
        }
        if (!msg.isComplete()) {
            // defensive: the SctpMessageCompletionHandler upstream must have merged the fragments
            LOGGER.warn("dropping incomplete SCTP Diameter message on stream {} (unordered: {})",
                    msg.streamIdentifier(), msg.isUnordered());
            return;
        }
        LOGGER.debug("processing SCTP Diameter message (payload protocol id {}) on stream {} (unordered: {})",
                payloadProtocolId, msg.streamIdentifier(), msg.isUnordered());
        // MessageToMessageDecoder releases the (refcounted) message after decode,
        // so retain the payload to let it survive into the next handler.
        out.add(msg.content().retain());
    }
}
