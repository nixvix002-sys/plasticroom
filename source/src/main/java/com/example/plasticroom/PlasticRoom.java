package com.example.plasticroom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod("plasticroom")
public class PlasticRoom {
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "plasticroom");

    static final RegistryObject<Item> KIT = ITEMS.register("room_kit", () -> new Kit());
    static final RegistryObject<Item> SEDATIVE = ITEMS.register("sedative",
            () -> new Item(new Item.Properties().stacksTo(16)));
    static final RegistryObject<Item> KNIFE = ITEMS.register("knife",
            () -> new SwordItem(Tiers.IRON, 4, -1.8f, new Item.Properties()));

    public PlasticRoom() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        bus.addListener(this::addToTab);
        MinecraftForge.EVENT_BUS.addListener(this::useOnVillager);
    }

    private void addToTab(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            e.accept(KIT.get());
            e.accept(SEDATIVE.get());
            e.accept(KNIFE.get());
        }
    }

    private void useOnVillager(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof Villager villager)) return;
        ItemStack stack = e.getItemStack();
        if (!stack.is(KIT.get()) && !stack.is(SEDATIVE.get())) return;

        // stop the trading screen from opening
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (e.getLevel().isClientSide) return;

        Player player = e.getEntity();
        if (stack.is(SEDATIVE.get())) {
            villager.setNoAi(!villager.isNoAi());
            say(player, villager.isNoAi() ? "Villager sedated" : "Villager woke up");
        } else {
            build((ServerLevel) e.getLevel(), player, villager);
        }
    }

    static void say(Player player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    static CompoundTag saved(Player player) {
        CompoundTag all = player.getPersistentData();
        if (!all.contains(Player.PERSISTED_NBT_TAG)) all.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return all.getCompound(Player.PERSISTED_NBT_TAG);
    }

    static void build(ServerLevel level, Player player, Villager villager) {
        CompoundTag data = saved(player);
        if (data.contains("plasticroom")) {
            say(player, "Remove your old room first (sneak + right-click)");
            return;
        }
        BlockPos center = villager.blockPosition();
        ListTag blocks = new ListTag();

        for (int x = -3; x <= 3; x++) {
            for (int y = -1; y <= 3; y++) {
                for (int z = -3; z <= 3; z++) {
                    BlockPos pos = center.offset(x, y, z);
                    BlockState old = level.getBlockState(pos);
                    // never touch chests and other containers, or bedrock
                    if (old.hasBlockEntity() || old.getDestroySpeed(level, pos) < 0) continue;

                    BlockState now = Blocks.AIR.defaultBlockState();
                    if (y == -1) now = Blocks.WHITE_CONCRETE.defaultBlockState();
                    else if (y == 3 || Math.abs(x) == 3 || Math.abs(z) == 3)
                        now = Blocks.WHITE_STAINED_GLASS.defaultBlockState();
                    if (y == 3 && x == 0 && z == 0) now = Blocks.SEA_LANTERN.defaultBlockState();

                    CompoundTag entry = new CompoundTag();
                    entry.put("pos", NbtUtils.writeBlockPos(pos));
                    entry.put("state", NbtUtils.writeBlockState(old));
                    blocks.add(entry);
                    level.setBlock(pos, now, 18);
                }
            }
        }

        villager.setNoAi(true);
        villager.teleportTo(center.getX() + .5, center.getY(), center.getZ() + .5);
        player.teleportTo(center.getX() + 2.5, center.getY(), center.getZ() + .5);

        CompoundTag room = new CompoundTag();
        room.put("blocks", blocks);
        room.putUUID("villager", villager.getUUID());
        room.putString("world", level.dimension().location().toString());
        data.put("plasticroom", room);
        say(player, "Plastic room ready");
    }

    static void remove(ServerLevel level, Player player) {
        CompoundTag data = saved(player);
        if (!data.contains("plasticroom")) {
            say(player, "No room to remove");
            return;
        }
        CompoundTag room = data.getCompound("plasticroom");
        if (!room.getString("world").equals(level.dimension().location().toString())) {
            say(player, "Your room is in another dimension");
            return;
        }
        ListTag blocks = room.getList("blocks", Tag.TAG_COMPOUND);
        if (!blocks.isEmpty()) {
            BlockPos first = NbtUtils.readBlockPos(blocks.getCompound(0).getCompound("pos"));
            if (!level.isLoaded(first)) {
                say(player, "Go closer to your room");
                return;
            }
        }
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag entry = blocks.getCompound(i);
            level.setBlock(NbtUtils.readBlockPos(entry.getCompound("pos")),
                    NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), entry.getCompound("state")), 18);
        }
        if (level.getEntity(room.getUUID("villager")) instanceof Villager villager) villager.setNoAi(false);
        data.remove("plasticroom");
        say(player, "Room removed");
    }

    static class Kit extends Item {
        Kit() {
            super(new Item.Properties().stacksTo(1));
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!player.isShiftKeyDown()) return InteractionResultHolder.pass(stack);
            if (!level.isClientSide) remove((ServerLevel) level, player);
            return InteractionResultHolder.success(stack);
        }
    }
}
