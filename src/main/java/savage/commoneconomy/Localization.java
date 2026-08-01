package savage.commoneconomy;

import net.minecraft.network.chat.Component;

public class Localization {

    public static String initMessage() {
        return "Savs Common Economy 正在初始化 (Minecraft 26.2 稳定版)...";
    }

    public static String shutdownMessage() {
        return "Savs Common Economy 正在关闭...";
    }

    public static String yourBalance(String amount) {
        return "你的余额: " + amount;
    }

    public static String playerNotFound() {
        return "经济数据库中未找到玩家。";
    }

    public static String paidTo(String amount, String target) {
        return "已向 " + target + " 支付 " + amount;
    }

    public static String receivedFrom(String amount, String sender) {
        return "已从 " + sender + " 收到 " + amount;
    }

    public static String insufficientFunds() {
        return "余额不足。";
    }

    public static String cannotPayYourself() {
        return "你不能支付给自己。";
    }

    public static String logSeparator() {
        return " → ";
    }

    public static String listItemPrefix() {
        return "• ";
    }

    public static String separator() {
        return " | ";
    }

    public static String buyLabel() {
        return "购买: ";
    }

    public static String sellLabel() {
        return "出售: ";
    }

    public static String withdrewBanknote(String amount) {
        return "已提取 " + amount + " 银行票据。";
    }

    public static String top10Balances() {
        return "--- 前 10 名余额 ---";
    }

    public static String rankBalance(int rank, String name, String amount) {
        return rank + ". " + name + ": " + amount;
    }

    public static String gaveTo(String amount, String target) {
        return "已给予 " + target + " " + amount;
    }

    public static String tookFrom(String amount, String target) {
        return "已从 " + target + " 扣除 " + amount;
    }

    public static String targetInsufficientFunds() {
        return "目标余额不足以扣除此金额。";
    }

    public static String setBalance(String target, String amount) {
        return "已设置 " + target + " 的余额为 " + amount;
    }

    public static String resetBalance(String target, String amount) {
        return "已重置 " + target + " 的余额为 " + amount;
    }

    public static String balanceResetByAdmin(String amount) {
        return "你的余额已被管理员重置为 " + amount;
    }

    public static String balanceSetByAdmin(String amount) {
        return "你的余额已被管理员设置为 " + amount;
    }

    public static String invalidTimeUnit() {
        return "无效的时间单位。请使用 s, m, h, 或 d。";
    }

    public static String searchingLogs(String target, int time, String unit) {
        return "正在搜索 " + target + " 在过去 " + time + unit + " 的日志...";
    }

    public static String noTransactionsFound() {
        return "未找到任何交易记录。";
    }

    public static String foundTransactions(int count, int page, int totalPages) {
        return "--- 找到 " + count + " 条交易记录 (第 " + page + "/" + totalPages + " 页) ---";
    }

    public static String previousPage() {
        return "[< 上一页]";
    }

    public static String nextPage() {
        return "[下一页 >]";
    }

    public static String notHoldingItem() {
        return "你手中没有物品。";
    }

    public static String itemCannotBeSold() {
        return "此物品无法出售。";
    }

    public static String worthOf(int count, String itemId, String totalValue, String unitPrice) {
        return count + "x " + itemId + " 的价值: " + totalValue + " (单价 " + unitPrice + ")";
    }

    public static String worthOfAll(int count, String itemId, String totalValue) {
        return "所有 " + count + "x " + itemId + " 在背包中的价值: " + totalValue;
    }

    public static String noItemsConfigured() {
        return "没有配置价值的物品。";
    }

    public static String itemWorthHeader() {
        return "--- 物品价值 ---";
    }

    public static String itemCannotBeSoldOrNotExist(String itemId) {
        return "物品 '" + itemId + "' 无法出售或不存在。";
    }

    public static String worthOfItem(String itemId, String price) {
        return itemId + " 的价值: " + price + " 每个";
    }

    public static String soldItem(int count, String itemId, String totalValue) {
        return "已出售 " + count + "x " + itemId + " 获得 " + totalValue;
    }

    public static String transactionFailed() {
        return "交易失败。";
    }

    public static String soldAllItems(int count, String itemId, String totalValue) {
        return "已出售全部 " + count + "x " + itemId + " 获得 " + totalValue;
    }

    public static String itemNotFound(String itemId) {
        return "未找到物品: " + itemId;
    }

    public static String itemNotForSale() {
        return "此物品不出售。";
    }

    public static String insufficientFundsCost(String cost) {
        return "余额不足！需要: " + cost;
    }

    public static String boughtItem(int amount, String itemId, String totalCost) {
        return "已购买 " + amount + "x " + itemId + " 花费 " + totalCost;
    }

    public static String shopCreated() {
        return "§a商店创建成功！";
    }

    public static String shopCreatedButSignFailed() {
        return "§e商店已创建，但放置标牌失败。请手动放置。";
    }

    public static String mustHoldItem() {
        return "§c必须手持物品才能创建商店！";
    }

    public static String mustLookAtChest() {
        return "§c必须看向一个箱子！";
    }

    public static String mustLookAtContainer() {
        return "§c必须看向一个箱子或容器！";
    }

    public static String shopAlreadyExists() {
        return "§c此处已有商店！";
    }

    public static String lookAtShopSignOrChest() {
        return "§c请看向商店标牌或箱子。";
    }

    public static String noShopAtLocation() {
        return "§c此位置没有商店。";
    }

    public static String shopInfoHeader() {
        return "§6--- 商店信息 ---";
    }

    public static String shopInfoOwner(String owner) {
        return "§e所有者: §f" + owner;
    }

    public static String shopInfoItem(String item) {
        return "§e物品: §f" + item;
    }

    public static String shopInfoPrice(String price) {
        return "§e价格: §f" + price;
    }

    public static String shopInfoType(boolean buying) {
        return "§e类型: §f" + (buying ? "购买" : "出售");
    }

    public static String shopInfoStock(boolean admin, int stock) {
        return "§e库存: §f" + (admin ? "无限" : String.valueOf(stock));
    }

    public static String noShopsOwned() {
        return "§e你没有拥有任何商店。";
    }

    public static String yourShopsHeader() {
        return "§6--- 你的商店 ---";
    }

    public static String shopConvertedToAdmin() {
        return "§a商店已转换为管理员商店。";
    }

    public static String exitRemoveMode() {
        return "§e已退出移除模式。";
    }

    public static String enterRemoveMode() {
        return "§6已进入移除模式。右键点击商店标牌以移除。";
    }

    public static String chestProtectedByShop() {
        return "§c此箱子受商店保护！只有所有者可以打开。";
    }

    public static String shopRemoved() {
        return "§a商店已移除！";
    }

    public static String dontOwnShop() {
        return "§c你不拥有此商店！";
    }

    public static String typeAmountToBuyOrSell(String action) {
        return "§e在聊天中输入你想" + action + "的数量。";
    }

    public static String typeAllToBuyOrSell(String action) {
        return "§e输入 'all' 以" + action + "所有物品。";
    }

    public static String invalidAmount() {
        return "§c无效的数量！交易已取消。";
    }

    public static String adminShopInfiniteStock() {
        return "§c管理员商店有无限库存！请输入具体数量购买。";
    }

    public static String cannotBreakShopChest() {
        return "§c无法破坏商店箱子！请使用 /shop remove 或先破坏标牌。";
    }

    public static String shopRemovedBySignBreak() {
        return "§e商店已移除（标牌被破坏）。";
    }

    public static String cannotBreakShopSign() {
        return "§c无法破坏此商店标牌！请使用 /shop remove。";
    }

    public static String shopOutOfStock() {
        return "§c商店已售罄！";
    }

    public static String notEnoughInventorySpace() {
        return "§c你的背包空间不足！";
    }

    public static String boughtFromShop(int amount, String itemName, String totalCost) {
        return "§a已从商店购买 " + amount + "x " + itemName + " 花费 " + totalCost + "。";
    }

    public static String transactionFailedItemError() {
        return "§c交易失败！物品转移错误。";
    }

    public static String insufficientFundsNeed(String cost) {
        return "§c余额不足！需要 " + cost;
    }

    public static String soldToAdminShop(int amount, String itemName, String totalPayout) {
        return "§a已将 " + amount + "x " + itemName + " 出售给管理员商店获得 " + totalPayout + "！";
    }

    public static String soldToShop(int amount, String itemName, String totalPayout) {
        return "§a已将 " + amount + "x " + itemName + " 出售给商店获得 " + totalPayout + "。";
    }

    public static String transactionFailedShopInventoryError() {
        return "§c交易失败！商店库存错误。";
    }

    public static String shopOwnerOutOfFunds() {
        return "§c商店所有者资金不足！";
    }

    public static String dontHaveRequiredItems() {
        return "§c你没有所需的物品！";
    }

    public static String shopNotEnoughStorageSpace() {
        return "§c商店没有足够的储存空间！";
    }

    public static String redeemedBanknote(String amount) {
        return "已兑现银行票据，获得 " + amount;
    }

    public static String failedToDepositBanknote() {
        return "兑现银行票据失败！票据已退回。";
    }

    public static String bankNoteName(String amount) {
        return "银行票据: " + amount;
    }

    public static String currencyName() {
        return "美元";
    }

    public static String transactionSuccess() {
        return "成功";
    }

    public static String transactionInsufficientFunds() {
        return "余额不足";
    }

    public static String economyBalanceSet(String amount) {
        return "[经济] 余额已设置为 " + amount;
    }

    public static String economyBalanceAdded(String amount) {
        return "[经济] +" + amount;
    }

    public static String economyBalanceSubtracted(String amount) {
        return "[经济] -" + amount;
    }

    public static String leftClickShopCreationPrompt() {
        return "§e请输入商店价格以创建商店（输入 'cancel' 取消）：";
    }

    public static String leftClickShopCreationCancelled() {
        return "§c已取消商店创建。";
    }

    public static String leftClickShopCreationInvalidPrice() {
        return "§c请输入有效的正数价格！创建已取消。";
    }

    public static String leftClickShopCreationSuccess() {
        return "§a商店创建成功！";
    }

    public static String leftClickShopCreationMovedTooFar() {
        return "§c你移动超過3格，商店創建已取消。";
    }
}