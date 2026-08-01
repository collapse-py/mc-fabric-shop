package savage.commoneconomy.shop;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import savage.commoneconomy.EconomyManager;
import savage.commoneconomy.Localization;
import savage.commoneconomy.shop.ShopType;
import savage.commoneconomy.config.ConfigManager;
import savage.commoneconomy.util.PermissionsHelper;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Manages pending shop interactions (buying/selling).
 */
public class ShopInteractionManager {
    private static class Holder {
        static final ShopInteractionManager INSTANCE = new ShopInteractionManager();
    }
    private final Map<UUID, PendingInteraction> pendingInteractions = new HashMap<>();
    private final Map<UUID, ShopCreationPending> creationPending = new HashMap<>();

    private ShopInteractionManager() {}

    public static ShopInteractionManager getInstance() {
        return Holder.INSTANCE;
    }

    public void register() {
        // Shop Interaction (Right-click sign)
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;

            BlockPos pos = hitResult.getBlockPos();
            
            // Protect Shop Chests from non-owners
            if (ShopManager.getInstance().isShopChest(pos)) {
                Shop shop = ShopManager.getInstance().getShop(pos);
                if (shop != null) {
                    boolean isOwner = shop.getOwnerId().equals(serverPlayer.getUUID());
                    boolean isAdmin = savage.commoneconomy.util.PermissionsHelper.check(serverPlayer, "savscommoneconomy.admin", 2);
                    
                    if (!isOwner && !isAdmin) {
                        serverPlayer.sendSystemMessage(Component.literal(Localization.chestProtectedByShop()));
                        return InteractionResult.FAIL;
                    }
                }
            }

            if (world.getBlockState(pos).getBlock() instanceof WallSignBlock) {
                BlockPos chestPos = ShopSignHelper.getAttachedChest(world, pos);
                Shop shop = ShopManager.getInstance().getShop(chestPos);

                if (shop != null) {
                    // Remove mode check
                    if (ShopCommands.isInRemoveMode(serverPlayer.getUUID())) {
                        if (shop.getOwnerId().equals(serverPlayer.getUUID()) || savage.commoneconomy.util.PermissionsHelper.check(serverPlayer, "savscommoneconomy.admin", 2)) {
                            ShopManager.getInstance().removeShop(chestPos);
                            world.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                            serverPlayer.sendSystemMessage(Component.literal(Localization.shopRemoved()));
                            ShopCommands.exitRemoveMode(serverPlayer.getUUID());
                            return InteractionResult.SUCCESS;
                        } else {
                            serverPlayer.sendSystemMessage(Component.literal(Localization.dontOwnShop()));
                            ShopCommands.exitRemoveMode(serverPlayer.getUUID());
                            return InteractionResult.FAIL;
                        }
                    }

                    // Initiate trade
                    addPendingInteraction(serverPlayer.getUUID(), shop, shop.isBuying());

                    String action = shop.isBuying() ? "出售" : "购买";
                    serverPlayer.sendSystemMessage(Component.literal(Localization.typeAmountToBuyOrSell(action)));
                    serverPlayer.sendSystemMessage(Component.literal(Localization.typeAllToBuyOrSell(action)));
                    return InteractionResult.SUCCESS;
                }
            }

            return InteractionResult.PASS;
        });

        // Left-Click Shop Creation
        AttackBlockCallback.EVENT.register((player, world, hand, pos, hitResult) -> {
            if (world.isClientSide() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;

            // Protect Shop Chests from non-owners on left-click too
            if (ShopManager.getInstance().isShopChest(pos)) {
                Shop shop = ShopManager.getInstance().getShop(pos);
                if (shop != null) {
                    boolean isOwner = shop.getOwnerId().equals(serverPlayer.getUUID());
                    boolean isAdmin = savage.commoneconomy.util.PermissionsHelper.check(serverPlayer, "savscommoneconomy.admin", 2);

                    if (!isOwner && !isAdmin) {
                        serverPlayer.sendSystemMessage(Component.literal(Localization.chestProtectedByShop()));
                        return InteractionResult.FAIL;
                    }
                }
            }

            if (ShopManager.getInstance().getShop(pos) == null) {
                BlockEntity be = world.getBlockEntity(pos);
                if (be instanceof Container && !player.getMainHandItem().isEmpty()) {
                    removePendingInteraction(serverPlayer.getUUID());
                    if (ConfigManager.getConfig().enableLeftClickShopCreation) {
                        if (!PermissionsHelper.check(serverPlayer, "savscommoneconomy.shop.create", 0)) {
                            serverPlayer.sendSystemMessage(Component.literal("§c你沒有權限建立商店。"));
                        } else {
                            addCreationPending(serverPlayer.getUUID(),
                                new ShopCreationPending(pos, player.level().dimension().identifier().toString(),
                                    player.getMainHandItem().copy(), System.currentTimeMillis(), serverPlayer.getOnPos()));
                            serverPlayer.sendSystemMessage(Component.literal(Localization.leftClickShopCreationPrompt()));
                        }
                    }
                }
            }

            return InteractionResult.PASS; // Always PASS, don't block breaking
        });

        // Shop Chat Listener (Amount input)
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
            ShopCreationPending creation = getCreationPending(sender.getUUID());
            if (creation != null) {
                if (creation.hasMovedTooFar(sender)) {
                    removeCreationPending(sender.getUUID());
                    sender.sendSystemMessage(Component.literal(Localization.leftClickShopCreationMovedTooFar()));
                    return false;
                }
                if (creation.isExpired()) {
                    removeCreationPending(sender.getUUID());
                    sender.sendSystemMessage(Component.literal(Localization.leftClickShopCreationCancelled()));
                    return false;
                }
                String content = message.signedContent().trim();
                if (content.equalsIgnoreCase("cancel")) {
                    removeCreationPending(sender.getUUID());
                    sender.sendSystemMessage(Component.literal(Localization.leftClickShopCreationCancelled()));
                    return false;
                }
                double price;
                try { price = Double.parseDouble(content); }
                catch (NumberFormatException e) {
                    sender.sendSystemMessage(Component.literal(Localization.leftClickShopCreationInvalidPrice()));
                    removeCreationPending(sender.getUUID());
                    return false;
                }
                if (price <= 0) {
                    sender.sendSystemMessage(Component.literal(Localization.leftClickShopCreationInvalidPrice()));
                    removeCreationPending(sender.getUUID());
                    return false;
                }
                BigDecimal bdPrice = BigDecimal.valueOf(price);
                Shop shop = ShopManager.getInstance().createShop(
                    creation.getChestPos(),
                    creation.getWorldId(),
                    sender.getUUID(),
                    sender.getName().getString(),
                    creation.getItem().copy(),
                    bdPrice,
                    false,
                    ShopType.PLAYER
                );
                if (ShopSignHelper.placeSign(sender.level(), creation.getChestPos(), shop, sender.getDirection())) {
                    sender.sendSystemMessage(Component.literal(Localization.leftClickShopCreationSuccess()));
                } else {
                    sender.sendSystemMessage(Component.literal(Localization.shopCreatedButSignFailed()));
                }
                removeCreationPending(sender.getUUID());
                ShopManager.getInstance().save();
                return false;
            }

            PendingInteraction interaction = getPendingInteraction(sender.getUUID());

            if (interaction != null) {
                if (interaction.isExpired()) {
                    removePendingInteraction(sender.getUUID());
                    return true;
                }

                String content = message.signedContent().trim();
                int amount = 0;
                boolean isAll = content.equalsIgnoreCase("all");

                if (!isAll) {
                    try {
                        amount = Integer.parseInt(content);
                        if (amount <= 0) throw new NumberFormatException();
                    } catch (NumberFormatException e) {
                        sender.sendSystemMessage(Component.literal(Localization.invalidAmount()));
                        removePendingInteraction(sender.getUUID());
                        return false;
                    }
                }

                Shop shop = interaction.getShop();
                if (interaction.isBuying()) {
                    // Shop buys (Player sells)
                    if (isAll) {
                        amount = 0;
                        for (int i = 0; i < sender.getInventory().getContainerSize(); i++) {
                            ItemStack stack = sender.getInventory().getItem(i);
                            if (ItemStack.isSameItemSameComponents(stack, shop.getItem())) amount += stack.getCount();
                        }
                        if (!shop.isAdmin()) {
                            int shopHasSpace = ShopStockCalculator.calculateStock((ServerLevel)sender.level(), shop);
                            amount = Math.min(amount, shopHasSpace);
                        }
                    }
                    ShopTransactionHandler.handleSale(sender, shop, (ServerLevel)sender.level(), amount);
                } else {
                    // Shop sells (Player buys)
                    if (isAll) {
                        if (shop.isAdmin()) {
                            sender.sendSystemMessage(Component.literal(Localization.adminShopInfiniteStock()));
                            removePendingInteraction(sender.getUUID());
                            return false;
                        }

                        java.math.BigDecimal balance = EconomyManager.getInstance().getCachedBalance(sender.getUUID());
                        int canAfford = balance.divideToIntegralValue(shop.getPrice()).intValue();
                        int shopHas = ShopStockCalculator.calculateStock((ServerLevel)sender.level(), shop);
                        int playerCanFit = ShopTransactionHandler.getAvailableSpace(sender, shop.getItem());
                        amount = Math.min(Math.min(canAfford, shopHas), playerCanFit);
                        if (amount > 2304) amount = 2304;
                    }
                    ShopTransactionHandler.handlePurchase(sender, shop, (ServerLevel)sender.level(), amount);
                }

                removePendingInteraction(sender.getUUID());
                return false; // Consume message
            }
            return true;
        });

        // Block Protection & Sign Destruction Removal
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, be) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) return true;

            // Protect Shop Chests
            if (ShopManager.getInstance().isShopChest(pos)) {
                serverPlayer.sendSystemMessage(Component.literal(Localization.cannotBreakShopChest()));
                return false;
            }

            // Handle Sign Breaking
            if (state.getBlock() instanceof WallSignBlock) {
                BlockPos chestPos = ShopSignHelper.getAttachedChest(world, pos);
                Shop shop = ShopManager.getInstance().getShop(chestPos);

                if (shop != null) {
                    boolean isOwner = shop.getOwnerId().equals(serverPlayer.getUUID());
                    boolean isAdmin = savage.commoneconomy.util.PermissionsHelper.check(serverPlayer, "savscommoneconomy.admin", 2);

                    if (isOwner || isAdmin) {
                        ShopManager.getInstance().removeShop(chestPos);
                        world.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        serverPlayer.sendSystemMessage(Component.literal(Localization.shopRemovedBySignBreak()));
                        return false; // Cancel vanilla break to prevent sign drop
                    } else {
                        serverPlayer.sendSystemMessage(Component.literal(Localization.cannotBreakShopSign()));
                        return false; // Cancel breaking
                    }
                }
            }

            // Cancel pending shop creation if chest is broken
            ShopCreationPending pending = getCreationPending(serverPlayer.getUUID());
            if (pending != null && pending.getChestPos().equals(pos) && state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock) {
                removeCreationPending(serverPlayer.getUUID());
                serverPlayer.sendSystemMessage(Component.literal(Localization.leftClickShopCreationCancelled()));
                return true; // Allow break, just cancel pending
            }

            return true;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            // Dirty Shop Sign Updates (every 1 second)
            // Only processes shops whose chest contents actually changed
            if (server.getTickCount() % 20 == 0) {
                java.util.Set<BlockPos> dirty = ShopManager.getInstance().consumeDirtyShops();
                if (!dirty.isEmpty()) {
                    for (ServerLevel world : server.getAllLevels()) {
                        String worldId = world.dimension().identifier().toString();
                        for (BlockPos chestPos : dirty) {
                            Shop shop = ShopManager.getInstance().getShop(chestPos);
                            if (shop != null && worldId.equals(shop.getWorldId())) {
                                BlockPos signPos = ShopSignHelper.findSignForChest(world, chestPos);
                                if (signPos != null) {
                                    ShopSignHelper.updateSign(world, signPos, shop);
                                }
                            }
                        }
                    }
                    // Persist updated stock values to disk
                    ShopManager.getInstance().save();
                }
            }
            
            // Orphan Shop Cleanup (every 5 seconds)
            if (server.getTickCount() % 100 == 0) {
                java.util.List<BlockPos> toRemove = new java.util.ArrayList<>();
                for (ServerLevel world : server.getAllLevels()) {
                    String worldId = world.dimension().identifier().toString();
                    for (Shop shop : ShopManager.getInstance().getAllShops()) {
                        if (worldId.equals(shop.getWorldId())) {
                            BlockPos chestPos = shop.getChestLocation();
                            if (!(world.getBlockState(chestPos).getBlock() instanceof net.minecraft.world.level.block.ChestBlock)) {
                                toRemove.add(chestPos);
                            }
                        }
                    }
                }
                for (BlockPos pos : toRemove) {
                    ShopManager.getInstance().removeShop(pos);
                }
            }

            // Cancel pending shop creation if player moved too far (every tick)
            java.util.List<UUID> creationToRemove = new java.util.ArrayList<>();
            for (Map.Entry<UUID, ShopCreationPending> entry : creationPending.entrySet()) {
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null && entry.getValue().hasMovedTooFar(player)) {
                    player.sendSystemMessage(Component.literal(Localization.leftClickShopCreationMovedTooFar()));
                    creationToRemove.add(entry.getKey());
                }
            }
            for (UUID uuid : creationToRemove) {
                creationPending.remove(uuid);
            }
        });
    }

    public void addPendingInteraction(UUID playerId, Shop shop, boolean isBuying) {
        pendingInteractions.put(playerId, new PendingInteraction(shop, isBuying));
    }

    public PendingInteraction getPendingInteraction(UUID playerId) {
        return pendingInteractions.get(playerId);
    }

    public void removePendingInteraction(UUID playerId) {
        pendingInteractions.remove(playerId);
    }

    public void addCreationPending(UUID playerId, ShopCreationPending pending) {
        creationPending.put(playerId, pending);
    }

    public ShopCreationPending getCreationPending(UUID playerId) {
        return creationPending.get(playerId);
    }

    public void removeCreationPending(UUID playerId) {
        creationPending.remove(playerId);
    }

    public static class PendingInteraction {
        private final Shop shop;
        private final boolean isBuying; // true if shop buys (player sells), false if shop sells (player buys)
        private final long timestamp;

        public PendingInteraction(Shop shop, boolean isBuying) {
            this.shop = shop;
            this.isBuying = isBuying;
            this.timestamp = System.currentTimeMillis();
        }

        public Shop getShop() { return shop; }
        public boolean isBuying() { return isBuying; }
        public boolean isExpired() {
            return System.currentTimeMillis() - timestamp > 30000; // 30 seconds expiry
        }
    }

    public static class ShopCreationPending {
        private final BlockPos chestPos;
        private final String worldId;
        private final ItemStack item;
        private final long timestamp;
        private final BlockPos originalPlayerPos;

        public ShopCreationPending(BlockPos chestPos, String worldId, ItemStack item, long timestamp, BlockPos originalPlayerPos) {
            this.chestPos = chestPos;
            this.worldId = worldId;
            this.item = item;
            this.timestamp = timestamp;
            this.originalPlayerPos = originalPlayerPos;
        }

        public BlockPos getChestPos() { return chestPos; }
        public String getWorldId() { return worldId; }
        public ItemStack getItem() { return item; }
        public boolean isExpired() {
            return System.currentTimeMillis() - timestamp > 30000; // 30 seconds expiry
        }
        public boolean hasMovedTooFar(ServerPlayer player) {
            if (originalPlayerPos == null) return false;
            return player.getOnPos().distSqr(originalPlayerPos) > 9.0; // 3 blocks squared
        }
    }
}
