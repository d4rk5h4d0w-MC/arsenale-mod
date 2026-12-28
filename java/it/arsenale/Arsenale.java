package it.arsenale;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

public class Arsenale implements ModInitializer {
    private static final List<Item> ALL = new ArrayList<>();
    public static final java.util.Map<Item, Item> AMMO = new java.util.HashMap<>();

    private static Identifier id(String n) { return Identifier.fromNamespaceAndPath("arsenale", n); }

    private static Item item(String n, Function<Item.Properties, Item> f) {
        var key = ResourceKey.create(Registries.ITEM, id(n));
        Item i = Registry.register(BuiltInRegistries.ITEM, key, f.apply(new Item.Properties().setId(key)));
        ALL.add(i);
        return i;
    }

    private static void gun(String n, GunItem.Stats s) {
        Item g = item(n, p -> new GunItem(p.durability(s.mag() + 1), s));
        AMMO.put(g, item("munizioni_" + n, Item::new));
    }

    @Override
    public void onInitialize() {
        gun("pistola", new GunItem.Stats(GunItem.Kind.BULLET, 5f, 6, 12, 1, 0.008, 48, false, 1.5f, 1.6f));
        gun("revolver", new GunItem.Stats(GunItem.Kind.BULLET, 10f, 14, 6, 1, 0.006, 56, false, 4f, 1.1f));
        gun("mp5", new GunItem.Stats(GunItem.Kind.BULLET, 3f, 2, 30, 1, 0.03, 40, true, 0.5f, 1.8f));
        gun("ak47", new GunItem.Stats(GunItem.Kind.BULLET, 6f, 3, 30, 1, 0.025, 64, true, 1.1f, 1.2f));
        gun("m4", new GunItem.Stats(GunItem.Kind.BULLET, 5f, 3, 30, 1, 0.012, 72, true, 0.7f, 1.4f));
        gun("pompa", new GunItem.Stats(GunItem.Kind.BULLET, 4f, 20, 6, 9, 0.07, 24, false, 6f, 0.8f));
        gun("cecchino", new GunItem.Stats(GunItem.Kind.BULLET, 24f, 35, 5, 1, 0, 160, false, 7f, 0.6f));
        gun("minigun", new GunItem.Stats(GunItem.Kind.BULLET, 3f, 1, 200, 1, 0.05, 56, true, 0.2f, 2.0f));
        gun("lanciarazzi", new GunItem.Stats(GunItem.Kind.ROCKET, 6f, 30, 1, 1, 0, 96, false, 5f, 0.5f));
        gun("lanciafiamme", new GunItem.Stats(GunItem.Kind.FLAME, 2f, 1, 150, 2, 0.09, 9, true, 0f, 1.0f));
        gun("fulmine", new GunItem.Stats(GunItem.Kind.THUNDER, 14f, 25, 8, 1, 0, 64, false, 2f, 1.9f));
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playC2S().register(Azione.TYPE, Azione.CODEC);
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Azione.TYPE, (a, ctx) -> {
            var p = ctx.player();
            var st = p.getMainHandItem();
            if (!(st.getItem() instanceof GunItem g) || !p.isAlive() || p.isSpectator()) return;
            var world = (net.minecraft.server.level.ServerLevel) p.level();
            if (a.ricarica()) g.reload(world, p, st); else g.shoot(world, p, st);
        });
        var vest = new ArmorMaterial(30, Map.of(ArmorType.CHESTPLATE, 9), 10, SoundEvents.ARMOR_EQUIP_IRON,
                3f, 0.2f, ItemTags.REPAIRS_IRON_ARMOR, ResourceKey.create(EquipmentAssets.ROOT_ID, id("giubbotto")));
        item("giubbotto", p -> new Item(p.humanoidArmor(vest, ArmorType.CHESTPLATE)));

        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("tab"), FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.arsenale"))
                .icon(() -> new ItemStack(ALL.get(6)))
                .displayItems((params, out) -> ALL.forEach(out::accept))
                .build());
    }
}
