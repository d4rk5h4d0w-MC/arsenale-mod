package it.arsenale;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record Azione(boolean ricarica) implements CustomPacketPayload {
    public static final Type<Azione> TYPE = new Type<>(Identifier.fromNamespaceAndPath("arsenale", "azione"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Azione> CODEC =
            StreamCodec.of((buf, a) -> buf.writeBoolean(a.ricarica()), buf -> new Azione(buf.readBoolean()));
    @Override public Type<Azione> type() { return TYPE; }
}
