package com.techmonkey.recipekeeper.net;

import com.techmonkey.recipekeeper.RecipeKeeper;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import io.netty.buffer.ByteBuf;

/** Packets between the editor screen and the server. Recipes travel as small JSON strings. */
public final class EditorPayloads {
    private EditorPayloads() {
    }

    private static final int MAX_CHARS = 1 << 20;

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RecipeKeeper.MOD_ID, path));
    }

    /** Server to client: open the editor with every recipe that makes an item. */
    public record Open(String data) implements CustomPacketPayload {
        public static final Type<Open> TYPE = payloadType("open_editor");
        public static final StreamCodec<ByteBuf, Open> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(MAX_CHARS), Open::data, Open::new);

        @Override
        public Type<Open> type() {
            return TYPE;
        }
    }

    /** Client to server: save this draft. */
    public record Save(String data) implements CustomPacketPayload {
        public static final Type<Save> TYPE = payloadType("save_recipe");
        public static final StreamCodec<ByteBuf, Save> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(MAX_CHARS), Save::data, Save::new);

        @Override
        public Type<Save> type() {
            return TYPE;
        }
    }

    /** Client to server: "disable" or "restore" a recipe id. */
    public record Action(String action, String id) implements CustomPacketPayload {
        public static final Type<Action> TYPE = payloadType("recipe_action");
        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Action::action, ByteBufCodecs.STRING_UTF8, Action::id, Action::new);

        @Override
        public Type<Action> type() {
            return TYPE;
        }
    }

    /** Server to client: a line for the editor's status bar. */
    public record Status(String message, boolean ok) implements CustomPacketPayload {
        public static final Type<Status> TYPE = payloadType("editor_status");
        public static final StreamCodec<ByteBuf, Status> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Status::message, ByteBufCodecs.BOOL, Status::ok, Status::new);

        @Override
        public Type<Status> type() {
            return TYPE;
        }
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().registerLarge(Open.TYPE, Open.CODEC, MAX_CHARS * 4);
        PayloadTypeRegistry.clientboundPlay().register(Status.TYPE, Status.CODEC);
        PayloadTypeRegistry.serverboundPlay().registerLarge(Save.TYPE, Save.CODEC, MAX_CHARS * 4);
        PayloadTypeRegistry.serverboundPlay().register(Action.TYPE, Action.CODEC);
    }
}
