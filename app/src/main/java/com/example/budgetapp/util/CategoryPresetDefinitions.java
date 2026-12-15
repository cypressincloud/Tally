package com.example.budgetapp.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 标准「预设分类」体系定义（支出 20 类 + 收入 10 类 + 自定义，共 31 个一级分类首字全局唯一）
 * 同时提供无 AI 时的本地确定性同义词映射表与 AI 记账消歧边界提示词。
 */
public final class CategoryPresetDefinitions {

    public static final String CUSTOM_CATEGORY = "自定义";

    private static final LinkedHashMap<String, List<String>> EXPENSE_TREE = new LinkedHashMap<>();
    private static final LinkedHashMap<String, List<String>> INCOME_TREE = new LinkedHashMap<>();

    // 本地兜底同义词字典：key 为小写关键词，value 为 [一级分类, 二级分类]
    private static final Map<String, String[]> EXPENSE_SYNONYMS = new HashMap<>();
    private static final Map<String, String[]> INCOME_SYNONYMS = new HashMap<>();

    // 宽泛平台/抓屏噪声词（不送入第 3 层模糊商户重猜，防止误判）
    private static final Set<String> NOISY_OR_BROAD_TEXTS = new HashSet<>(Arrays.asList(
            "京东购物", "淘宝购物", "拼多多购物", "抖省省消费", "千问消费",
            "获得森林能量", "取餐中", "微信支付", "支付宝", "个人转账", "微信转账收款"
    ));

    // 属于宽泛模糊桶的旧一级分类（当二级分类为空且有有效商户文本时，第 3 层可进一步细化）
    private static final Set<String> AMBIGUOUS_EXPENSE_OLD_CATS = new HashSet<>(Arrays.asList(
            "购物", "微信", "支付宝", "其他", "其它", "杂项", "自定义", "日常", "消费"
    ));
    private static final Set<String> AMBIGUOUS_INCOME_OLD_CATS = new HashSet<>(Arrays.asList(
            "收入", "转账", "微信", "支付宝", "其他", "其它", "自定义"
    ));

    static {
        // ==================== 支出 20 大类（首字全唯一） ====================
        EXPENSE_TREE.put("餐饮", Arrays.asList("早餐", "午餐", "晚餐", "夜宵", "外卖", "聚餐", "咖啡饮品", "零食水果", "买菜生鲜", "烟酒茶"));
        EXPENSE_TREE.put("交通", Arrays.asList("公交地铁", "打车网约", "共享单车", "加油充电", "停车过路", "火车高铁", "机票船票", "车辆保养", "违章罚款"));
        EXPENSE_TREE.put("购物", Arrays.asList("日用百货", "美妆护肤", "家居用品", "个护清洁", "箱包配饰", "网购拼单", "快递运费"));
        EXPENSE_TREE.put("服饰", Arrays.asList("上衣外套", "裤装裙装", "鞋靴", "内衣袜子", "配饰帽子", "洗衣干洗", "裁缝修补"));
        EXPENSE_TREE.put("居家", Arrays.asList("房租房贷", "物业费", "水电燃气", "宽带固话", "家政保洁", "维修安装", "家具家电", "装修建材"));
        EXPENSE_TREE.put("娱乐", Arrays.asList("电影演出", "游戏充值", "桌游密室", "影音会员", "动漫周边", "足疗按摩", "休闲玩乐"));
        EXPENSE_TREE.put("医疗", Arrays.asList("挂号诊费", "买药保健", "体检疫苗", "牙科眼科", "住院手术", "医疗器械"));
        EXPENSE_TREE.put("教育", Arrays.asList("书籍资料", "网课培训", "考试报名", "文具耗材", "学费杂费", "知识付费"));
        EXPENSE_TREE.put("数码", Arrays.asList("手机电脑", "配件外设", "软件订阅", "云盘服务", "AI 工具", "维修贴膜", "摄影器材"));
        EXPENSE_TREE.put("通讯", Arrays.asList("手机话费", "流量包", "国际漫游", "号码月租"));
        EXPENSE_TREE.put("运动", Arrays.asList("健身房", "球类场馆", "游泳瑜伽", "运动装备", "户外徒步", "私教课程"));
        EXPENSE_TREE.put("旅游", Arrays.asList("酒店民宿", "景点门票", "跟团导游", "签证保险", "当地交通", "特产伴手"));
        EXPENSE_TREE.put("人情", Arrays.asList("红包转账", "请客吃饭", "节日礼物", "婚礼份子", "孝敬长辈", "探望慰问"));
        EXPENSE_TREE.put("宠物", Arrays.asList("宠粮零食", "猫砂用品", "宠物医疗", "洗澡美容", "寄养绝育", "玩具窝垫"));
        EXPENSE_TREE.put("育儿", Arrays.asList("奶粉辅食", "纸尿裤", "童装玩具", "早教托育", "母婴用品", "儿童医疗"));
        EXPENSE_TREE.put("丽人", Arrays.asList("理发造型", "美甲美睫", "美容护理", "医美项目", "SPA 养生"));
        EXPENSE_TREE.put("办公", Arrays.asList("办公用品", "打印复印", "差旅垫付", "行业工具", "商务应酬", "邮寄快递"));
        EXPENSE_TREE.put("金融", Arrays.asList("商业保险", "手续费", "利息罚息", "税费代缴", "投资亏损", "分期息费"));
        EXPENSE_TREE.put("公益", Arrays.asList("慈善捐款", "助学帮扶", "祈福香火", "志愿物资"));
        EXPENSE_TREE.put("杂项", Arrays.asList("丢失损耗", "罚款赔付", "临时垫付", "证件办理", "其他支出"));

        // ==================== 收入 10 大类（首字全唯一） ====================
        INCOME_TREE.put("工资", Arrays.asList("基本薪资", "加班费", "津贴补贴", "试用薪资"));
        INCOME_TREE.put("奖金", Arrays.asList("绩效奖金", "年终奖", "项目提成", "全勤奖", "股权激励"));
        INCOME_TREE.put("投资", Arrays.asList("股票收益", "基金分红", "银行利息", "理财收益", "债券国债", "贵金属"));
        INCOME_TREE.put("兼职", Arrays.asList("副业接单", "自媒体创作", "稿费版税", "咨询家教", "跑腿代驾"));
        INCOME_TREE.put("礼金", Arrays.asList("节日红包", "长辈给钱", "婚礼收礼", "生日礼金"));
        INCOME_TREE.put("报销", Arrays.asList("差旅报销", "办公报销", "医保报销", "保险理赔"));
        INCOME_TREE.put("退款", Arrays.asList("网购退款", "退税退费", "押金退还", "退票返款"));
        INCOME_TREE.put("闲置", Arrays.asList("二手转卖", "旧物回收", "数码出清", "闲置出租"));
        INCOME_TREE.put("经营", Arrays.asList("店铺营收", "房租收入", "版权授权", "合伙分红"));
        INCOME_TREE.put("补贴", Arrays.asList("政府补贴", "消费返现", "平台返利", "中奖彩票", "奖学金"));

        // ==================== 支出本地同义词字典 ====================
        putExpSyn("外卖", "餐饮", "外卖");
        putExpSyn("食堂", "餐饮", "午餐");
        putExpSyn("奶茶", "餐饮", "咖啡饮品");
        putExpSyn("咖啡", "餐饮", "咖啡饮品");
        putExpSyn("饮料", "餐饮", "咖啡饮品");
        putExpSyn("零食", "餐饮", "零食水果");
        putExpSyn("水果", "餐饮", "零食水果");
        putExpSyn("买菜", "餐饮", "买菜生鲜");
        putExpSyn("生鲜", "餐饮", "买菜生鲜");
        putExpSyn("早餐", "餐饮", "早餐");
        putExpSyn("午餐", "餐饮", "午餐");
        putExpSyn("晚餐", "餐饮", "晚餐");
        putExpSyn("夜宵", "餐饮", "夜宵");
        putExpSyn("聚餐", "餐饮", "聚餐");
        putExpSyn("餐饮", "餐饮", "");

        putExpSyn("打车", "交通", "打车网约");
        putExpSyn("网约车", "交通", "打车网约");
        putExpSyn("公交", "交通", "公交地铁");
        putExpSyn("公交卡", "交通", "公交地铁");
        putExpSyn("地铁", "交通", "公交地铁");
        putExpSyn("大巴", "交通", "火车高铁");
        putExpSyn("高铁", "交通", "火车高铁");
        putExpSyn("火车", "交通", "火车高铁");
        putExpSyn("机票", "交通", "机票船票");
        putExpSyn("加油", "交通", "加油充电");
        putExpSyn("充电", "交通", "加油充电");
        putExpSyn("停车", "交通", "停车过路");
        putExpSyn("交通", "交通", "");

        putExpSyn("日用", "购物", "日用百货");
        putExpSyn("百货", "购物", "日用百货");
        putExpSyn("超市", "购物", "日用百货");
        putExpSyn("快递", "购物", "快递运费");
        putExpSyn("闲鱼", "购物", "网购拼单");
        putExpSyn("购物", "购物", "");

        putExpSyn("衣服", "服饰", "上衣外套");
        putExpSyn("服装", "服饰", "上衣外套");
        putExpSyn("鞋", "服饰", "鞋靴");
        putExpSyn("服饰", "服饰", "");

        putExpSyn("电费", "居家", "水电燃气");
        putExpSyn("水费", "居家", "水电燃气");
        putExpSyn("燃气", "居家", "水电燃气");
        putExpSyn("水电", "居家", "水电燃气");
        putExpSyn("网费", "居家", "宽带固话");
        putExpSyn("宽带", "居家", "宽带固话");
        putExpSyn("房租", "居家", "房租房贷");
        putExpSyn("房贷", "居家", "房租房贷");
        putExpSyn("物业", "居家", "物业费");
        putExpSyn("居家", "居家", "");

        putExpSyn("steam", "娱乐", "游戏充值");
        putExpSyn("游戏", "娱乐", "游戏充值");
        putExpSyn("桌游", "娱乐", "桌游密室");
        putExpSyn("电影", "娱乐", "电影演出");
        putExpSyn("会员", "娱乐", "影音会员");
        putExpSyn("娱乐", "娱乐", "");

        putExpSyn("医疗", "医疗", "");
        putExpSyn("买药", "医疗", "买药保健");
        putExpSyn("看病", "医疗", "挂号诊费");
        putExpSyn("体检", "医疗", "体检疫苗");

        putExpSyn("教育", "教育", "");
        putExpSyn("书籍", "教育", "书籍资料");
        putExpSyn("学费", "教育", "学费杂费");
        putExpSyn("考试", "教育", "考试报名");

        putExpSyn("数码", "数码", "");
        putExpSyn("手机", "数码", "手机电脑");
        putExpSyn("电脑", "数码", "手机电脑");
        putExpSyn("软件", "数码", "软件订阅");

        putExpSyn("话费", "通讯", "手机话费");
        putExpSyn("流量", "通讯", "流量包");
        putExpSyn("通讯", "通讯", "");

        putExpSyn("运动", "运动", "");
        putExpSyn("健身", "运动", "健身房");

        putExpSyn("旅游", "旅游", "");
        putExpSyn("酒店", "旅游", "酒店民宿");
        putExpSyn("民宿", "旅游", "酒店民宿");
        putExpSyn("门票", "旅游", "景点门票");

        putExpSyn("红包", "人情", "红包转账");
        putExpSyn("礼金", "人情", "婚礼份子");
        putExpSyn("送礼", "人情", "节日礼物");
        putExpSyn("人情", "人情", "");

        putExpSyn("宠物", "宠物", "");
        putExpSyn("育儿", "育儿", "");

        putExpSyn("剪发", "丽人", "理发造型");
        putExpSyn("理发", "丽人", "理发造型");
        putExpSyn("美甲", "丽人", "美甲美睫");
        putExpSyn("美容", "丽人", "美容护理");
        putExpSyn("丽人", "丽人", "");

        putExpSyn("办公", "办公", "");
        putExpSyn("打印", "办公", "打印复印");

        putExpSyn("保险", "金融", "商业保险");
        putExpSyn("手续费", "金融", "手续费");
        putExpSyn("金融", "金融", "");

        putExpSyn("公益", "公益", "");
        putExpSyn("捐款", "公益", "慈善捐款");

        putExpSyn("政务", "杂项", "证件办理");
        putExpSyn("证件", "杂项", "证件办理");
        putExpSyn("杂项", "杂项", "");
        putExpSyn("其他", "杂项", "其他支出");
        putExpSyn("微信", "杂项", "其他支出");

        // ==================== 收入本地同义词字典 ====================
        putIncSyn("工资", "工资", "基本薪资");
        putIncSyn("薪资", "工资", "基本薪资");
        putIncSyn("加班", "工资", "加班费");
        putIncSyn("软件收入", "兼职", "副业接单");
        putIncSyn("奖金", "奖金", "绩效奖金");
        putIncSyn("年终奖", "奖金", "年终奖");
        putIncSyn("投资", "投资", "理财收益");
        putIncSyn("理财", "投资", "理财收益");
        putIncSyn("利息", "投资", "银行利息");
        putIncSyn("兼职", "兼职", "副业接单");
        putIncSyn("副业", "兼职", "副业接单");
        putIncSyn("红包", "礼金", "节日红包");
        putIncSyn("礼金", "礼金", "节日红包");
        putIncSyn("生活费", "礼金", "长辈给钱");
        putIncSyn("报销", "报销", "办公报销");
        putIncSyn("退款", "退款", "网购退款");
        putIncSyn("退税", "退款", "退税退费");
        putIncSyn("闲鱼", "闲置", "二手转卖");
        putIncSyn("闲置", "闲置", "二手转卖");
        putIncSyn("二手", "闲置", "二手转卖");
        putIncSyn("经营", "经营", "店铺营收");
        putIncSyn("房租", "经营", "房租收入");
        putIncSyn("返利", "补贴", "平台返利");
        putIncSyn("返现", "补贴", "消费返现");
        putIncSyn("补贴", "补贴", "政府补贴");
        putIncSyn("转账", "礼金", "节日红包");
        putIncSyn("收入", "工资", "");
        putIncSyn("其他", "补贴", "");
    }

    private CategoryPresetDefinitions() {
    }

    private static void putExpSyn(String key, String cat, String sub) {
        EXPENSE_SYNONYMS.put(key.toLowerCase(Locale.ROOT), new String[]{cat, sub});
    }

    private static void putIncSyn(String key, String cat, String sub) {
        INCOME_SYNONYMS.put(key.toLowerCase(Locale.ROOT), new String[]{cat, sub});
    }

    public static List<String> getPresetExpenseCategories() {
        List<String> list = new ArrayList<>(EXPENSE_TREE.keySet());
        list.add(CUSTOM_CATEGORY);
        return list;
    }

    public static List<String> getPresetIncomeCategories() {
        List<String> list = new ArrayList<>(INCOME_TREE.keySet());
        list.add(CUSTOM_CATEGORY);
        return list;
    }

    public static Map<String, List<String>> getPresetExpenseTree() {
        return Collections.unmodifiableMap(EXPENSE_TREE);
    }

    public static Map<String, List<String>> getPresetIncomeTree() {
        return Collections.unmodifiableMap(INCOME_TREE);
    }

    public static List<String> getPresetSubCategories(String parentCategory) {
        if (parentCategory == null) return Collections.emptyList();
        List<String> subs = EXPENSE_TREE.get(parentCategory);
        if (subs != null) return new ArrayList<>(subs);
        subs = INCOME_TREE.get(parentCategory);
        if (subs != null) return new ArrayList<>(subs);
        return Collections.emptyList();
    }

    public static boolean isPresetCategoryName(String name) {
        if (name == null) return false;
        return EXPENSE_TREE.containsKey(name) || INCOME_TREE.containsKey(name) || CUSTOM_CATEGORY.equals(name);
    }

    public static boolean isValidPresetCategory(int type, String cat) {
        if (cat == null) return false;
        return type == 1 ? INCOME_TREE.containsKey(cat) : EXPENSE_TREE.containsKey(cat);
    }

    public static boolean isValidPresetSubCategory(int type, String cat, String sub) {
        if (cat == null || sub == null || sub.isEmpty()) return false;
        List<String> subs = type == 1 ? INCOME_TREE.get(cat) : EXPENSE_TREE.get(cat);
        return subs != null && subs.contains(sub);
    }

    public static boolean isNoisyOrBroadText(String cleanText) {
        if (cleanText == null) return true;
        String trimmed = cleanText.trim();
        return trimmed.isEmpty() || NOISY_OR_BROAD_TEXTS.contains(trimmed);
    }

    public static boolean isAmbiguousOldCategory(int type, String oldCategory, String oldSubCategory) {
        if (oldSubCategory != null && !oldSubCategory.trim().isEmpty()) {
            return false;
        }
        String c = oldCategory == null ? "" : oldCategory.trim();
        if (c.isEmpty()) return true;
        return type == 1 ? AMBIGUOUS_INCOME_OLD_CATS.contains(c) : AMBIGUOUS_EXPENSE_OLD_CATS.contains(c);
    }

    /**
     * 使用本地确定性同义词字典尝试映射旧分类组合。
     * 优先匹配更具体的 oldSubCategory，再匹配 oldCategory；若命中则返回 [newCat, newSub]，否则返回 null。
     */
    public static String[] resolveByLocalDictionary(int type, String oldCategory, String oldSubCategory) {
        Map<String, String[]> dict = type == 1 ? INCOME_SYNONYMS : EXPENSE_SYNONYMS;
        String sub = oldSubCategory == null ? "" : oldSubCategory.trim();
        String cat = oldCategory == null ? "" : oldCategory.trim();

        // 1. 优先精确匹配旧二级分类（例如 购物·电费 -> 居家·水电燃气）
        if (!sub.isEmpty()) {
            String[] hit = dict.get(sub.toLowerCase(Locale.ROOT));
            if (hit != null) return new String[]{hit[0], hit[1]};
            for (Map.Entry<String, String[]> e : dict.entrySet()) {
                if (sub.toLowerCase(Locale.ROOT).contains(e.getKey()) && e.getKey().length() >= 2) {
                    return new String[]{e.getValue()[0], e.getValue()[1]};
                }
            }
        }

        // 2. 再匹配旧一级分类
        if (!cat.isEmpty()) {
            String[] hit = dict.get(cat.toLowerCase(Locale.ROOT));
            if (hit != null) return new String[]{hit[0], hit[1]};
            for (Map.Entry<String, String[]> e : dict.entrySet()) {
                if (cat.toLowerCase(Locale.ROOT).contains(e.getKey()) && e.getKey().length() >= 2) {
                    return new String[]{e.getValue()[0], e.getValue()[1]};
                }
            }
        }
        return null;
    }

    /**
     * 开启「预设分类」后附加到 AI 记账 System Prompt 的极简消歧边界规则。
     */
    public static String buildAiDisambiguationRules() {
        return "\n\n【标准预设分类消歧边界规则】"
                + "\n1. 餐饮 vs 购物：可直接吃喝的食品、外卖、饮品、零食生鲜归「餐饮」；日化洗护、纸巾百货、非食品超市采购归「购物」。"
                + "\n2. 服饰 vs 购物：穿戴在身上的衣服、裤子、鞋袜归「服饰」；美妆护肤、箱包、日用百货归「购物」。"
                + "\n3. 娱乐 vs 数码：视频/音乐/游戏会员与线下玩乐归「娱乐」；软件工具订阅、云盘、服务器、AI 会员与电子硬件归「数码」。"
                + "\n4. 交通 vs 旅游：日常通勤、打车、加油停车归「交通」；明确带有出游、酒店民宿、景区门票属性归「旅游」。"
                + "\n5. 餐饮 vs 人情：日常自吃或普通 AA 归「餐饮」；明确请客送礼、发红包、给长辈生活费归「人情」。"
                + "\n6. 居家 vs 通讯：手机话费与流量包归「通讯」；家庭宽带、水电燃气、房租物业归「居家」。"
                + "\n7. 杂项兜底：仅当无法合理归入前 19 个支出大类时才使用「杂项」。";
    }
}
