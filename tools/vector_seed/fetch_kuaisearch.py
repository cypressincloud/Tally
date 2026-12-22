# -*- coding: utf-8 -*-
"""
流式拉取 2025/2026 开源中文电商数据集 KuaiSearch (benchen4395/KuaiSearch, items_lite/train.jsonl)，
清洗营销词并精准映射到本应用 20 大类 / 二级分类体系，输出均衡的真实网购/商超训练语料：
  tools/vector_seed/kuaisearch_aligned_2026.json
"""

import json
import os
import re
import time
from collections import defaultdict
import requests

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
OUT_PATH = os.path.join(BASE_DIR, "kuaisearch_aligned_2026.json")
URL = "https://huggingface.co/datasets/benchen4395/KuaiSearch/resolve/main/items_lite/train.jsonl"

# 最多扫描的流式商品数 & 每个二级分类最多保留的样本数（避免女装等大类淹没其他类）
MAX_SCAN = 320000
MAX_PER_SUB = 700
# 食品零食、日化清洁等高频记账类适当多留一些样本
BOOST_SUBS = {
    ("餐饮", "零食水果"): 1600,
    ("餐饮", "买菜生鲜"): 1200,
    ("餐饮", "咖啡饮品"): 900,
    ("餐饮", "烟酒茶"): 800,
    ("购物", "个护清洁"): 1200,
    ("购物", "日用百货"): 1200,
    ("购物", "美妆护肤"): 1000,
    ("购物", "家居用品"): 1000,
    ("数码", "配件外设"): 900,
    ("数码", "手机电脑"): 800,
}

# 清洗电商标题里的常见营销噪音，更贴近 AI 截图摘要与实际消费描述
BRACKET_RE = re.compile(r"【[^】]{1,16}】|\[[^\]]{1,16}\]|（[^）]{1,16}）|\([^)]{1,16}\)")
PROMO_WORDS = [
    "包邮", "正品", "旗舰店", "官方正品", "新款", "新品", "特价", "秒杀", "爆款", "网红",
    "热卖", "清仓", "甩卖", "买一送一", "买二送一", "拍一发二", "拍1发2", "拍1发3",
    "顺丰", "次日达", "百亿补贴", "限时", "福利", "特惠", "直降", "现货", "抖音同款",
    "小红书同款", "明星同款", "直播间", "专享", "推荐", "必买", "好物", "严选",
    "2024", "2025", "2026", "春季", "夏季", "秋季", "冬季", "秋冬", "春夏", "四季",
]
SPEC_RE = re.compile(r"\b\d+(?:\.\d+)?\s*(?:ml|ML|g|G|kg|KG|L|cm|mm|寸|斤|克|千克|毫升|升|支|瓶|袋|盒|包|桶|件|套|对|双|片|粒|颗|抽|卷)\b")
MULTI_SPACE = re.compile(r"\s+")


def clean_ecom_title(title: str, brand: str = "") -> str:
    if not title:
        return ""
    s = BRACKET_RE.sub(" ", title)
    for w in PROMO_WORDS:
        s = s.replace(w, " ")
    s = SPEC_RE.sub(" ", s)
    s = MULTI_SPACE.sub(" ", s).strip(" -_/|,，。、·")
    # 截断过长堆砌标题，保留前 22 个字符（核心品名通常在前部）
    if len(s) > 24:
        s = s[:24].strip()
    if brand and brand not in ("其他/other", "无品牌", "UNKNOWN", "其他", "other"):
        b = brand.strip()
        if 1 < len(b) <= 8 and b not in s:
            s = b + s
    return s.strip()


def map_category(l1: str, l2: str, l3: str, title: str):
    """把 KuaiSearch 三级类目精准映射到本应用的 (category, subCategory)。返回 None 表示丢弃。"""
    t = title or ""
    l2 = l2 or ""
    l3 = l3 or ""
    all_cat = f"{l1}|{l2}|{l3}"

    # 排除明显不属于个人日常消费的工业/农资/B2B/二手杂项
    if any(k in all_cat for k in ("农机", "农资", "化肥", "农药", "种子", "饲料", "工业", "机床", "二手", "情趣", "信鸽", "赛鸽", "养殖")):
        return None

    # ---- 餐饮 ----
    if l1 in ("零食/坚果/特产", "速食/干货"):
        return ("餐饮", "零食水果")
    if l1 == "咖啡/麦片/冲饮":
        if any(k in all_cat + t for k in ("麦片", "燕麦", "藕粉", "黑芝麻糊")):
            return ("餐饮", "零食水果")
        return ("餐饮", "咖啡饮品")
    if l1 in ("生鲜", "粮油调味"):
        if any(k in all_cat for k in ("水果", "果干", "草莓", "车厘子", "榴莲", "苹果", "柑橘", "芒果")):
            return ("餐饮", "零食水果")
        return ("餐饮", "买菜生鲜")
    if l1 in ("酒类", "茶"):
        return ("餐饮", "烟酒茶")

    # ---- 购物 ----
    if l1 == "个护清洁":
        return ("购物", "个护清洁")
    if l1 in ("美容护肤", "美妆"):
        return ("购物", "美妆护肤")
    if l1 in ("家纺", "收纳整理", "厨房卫浴"):
        return ("购物", "家居用品")
    if l1 == "家居生活":
        if any(k in all_cat + t for k in ("纸巾", "抽纸", "卷纸", "垃圾袋", "保鲜膜", "雨伞", "保温杯", "水杯", "电池", "一次性")):
            return ("购物", "日用百货")
        return ("购物", "家居用品")
    if l1 == "鲜花绿植/农资":
        if any(k in all_cat + t for k in ("鲜花", "花束", "玫瑰", "康乃馨", "绿植", "多肉", "盆栽")):
            return ("购物", "家居用品")
        return None
    if l1 in ("箱包/饰品", "手表/钟表", "黄金/彩宝/钻石/珍珠", "翡翠/和田玉/琥珀/蜜蜡/其他玉石"):
        return ("购物", "箱包配饰")

    # ---- 服饰 ----
    if l1 in ("女装", "男装"):
        if any(k in l2 + l3 for k in ("裤", "裙", "牛仔")):
            return ("服饰", "裤装裙装")
        return ("服饰", "上衣外套")
    if l1 in ("女鞋", "男鞋"):
        return ("服饰", "鞋靴")
    if l1 == "内衣/家居服/袜子":
        return ("服饰", "内衣袜子")
    if l1 == "服饰配件/皮带/帽子/围巾":
        return ("服饰", "配饰帽子")

    # ---- 居家 ----
    if l1 in ("家用电器", "住宅家具"):
        return ("居家", "家具家电")
    if l1 in ("基础建材", "家装灯饰光源", "家装主材"):
        return ("居家", "装修建材")

    # ---- 娱乐 ----
    if l1 == "游戏/模玩/动漫周边/cos/桌游":
        return ("娱乐", "动漫周边")

    # ---- 医疗 ----
    if l1 in ("医药", "营养健康"):
        return ("医疗", "买药保健")
    if l1 == "医疗保健":
        if any(k in all_cat + t for k in ("血压", "血糖", "体温", "制氧", "雾化", "轮椅", "拐杖", "护腰", "护膝", "仪器", "理疗")):
            return ("医疗", "医疗器械")
        return ("医疗", "买药保健")

    # ---- 教育 ----
    if l1 == "文化用品/学习用具":
        return ("教育", "文具耗材")
    if l1 == "书籍/杂志/报纸":
        return ("教育", "书籍资料")

    # ---- 数码 ----
    if l1 == "手机/数码/电脑办公":
        if any(k in all_cat for k in ("手机", "平板", "笔记本", "台式", "显示器", "智能手表", "手环", "电纸书")) and not any(k in all_cat for k in ("壳", "膜", "线", "支架", "配件", "套")):
            return ("数码", "手机电脑")
        if any(k in all_cat for k in ("相机", "镜头", "摄影", "无人机", "云台", "三脚架", "拍立得")):
            return ("数码", "摄影器材")
        if any(k in all_cat for k in ("贴膜", "钢化膜", "水凝膜", "维修")):
            return ("数码", "维修贴膜")
        return ("数码", "配件外设")

    # ---- 通讯 ----
    if l1 == "运营商业务":
        if "流量" in all_cat + t:
            return ("通讯", "流量包")
        return ("通讯", "手机话费")

    # ---- 运动 ----
    if l1 in ("瑜伽舞蹈/健身/体育/护具", "运动户外鞋服", "户外/垂钓装备"):
        return ("运动", "运动装备")

    # ---- 宠物 ----
    if l1 == "宠物生活":
        if any(k in all_cat + t for k in ("粮", "零食", "罐头", "冻干", "猫条", "营养膏", "羊奶粉")):
            return ("宠物", "宠粮零食")
        if any(k in all_cat + t for k in ("猫砂", "尿垫", "猫砂盆", "除臭", "拾便")):
            return ("宠物", "猫砂用品")
        if any(k in all_cat + t for k in ("医疗", "驱虫", "药", "疫苗", "滴耳", "眼药", "益生菌", "体外")):
            return ("宠物", "宠物医疗")
        if any(k in all_cat + t for k in ("沐浴", "香波", "梳", "剪指甲", "美容", "洗护", "吹水")):
            return ("宠物", "洗澡美容")
        return ("宠物", "玩具窝垫")

    # ---- 育儿 ----
    if l1 in ("童装/婴儿装/亲子装", "童鞋/婴儿鞋/亲子鞋", "婴童/寝居用品", "孕产妇用品"):
        return ("育儿", "童装用品")
    if l1 == "零食/辅食/奶粉/营养品":
        return ("育儿", "奶粉辅食")
    if l1 == "婴童尿裤":
        return ("育儿", "纸尿裤")
    if l1 == "玩具/早教益智":
        return ("育儿", "玩具绘本")

    # ---- 办公 ----
    if l1 == "办公设备/办公用品":
        return ("办公", "办公耗材")

    # ---- 交通 ----
    if l1 == "汽车农机后市场":
        if any(k in all_cat + t for k in ("机油", "玻璃水", "洗车", "雨刷", "滤芯", "轮胎", "贴膜", "保养", "脚垫", "坐垫", "行车记录仪", "车载")):
            return ("交通", "车辆保养")
        return None

    # ---- 人情 ----
    if l1 == "节庆用品/礼品":
        if any(k in all_cat + t for k in ("礼盒", "礼品", "礼物", "伴手礼", "红包")):
            return ("人情", "节日礼物")
        return None

    return None


def main():
    t0 = time.time()
    print(f"Streaming KuaiSearch items from {URL} (max_scan={MAX_SCAN})...")
    r = requests.get(URL, stream=True, timeout=60)
    r.raise_for_status()

    buckets = defaultdict(list)
    seen_texts = set()
    scanned = 0
    kept = 0

    for raw in r.iter_lines():
        if not raw:
            continue
        scanned += 1
        try:
            d = json.loads(raw.decode("utf-8"))
        except Exception:
            continue

        l1 = d.get("category_level1_name", "")
        l2 = d.get("category_level2_name", "")
        l3 = d.get("category_level3_name", "")
        title = d.get("item_title", "")
        brand = d.get("brand_name", "")

        mapped = map_category(l1, l2, l3, title)
        if not mapped:
            if scanned >= MAX_SCAN:
                break
            continue

        limit = BOOST_SUBS.get(mapped, MAX_PER_SUB)
        if len(buckets[mapped]) >= limit:
            if scanned >= MAX_SCAN:
                break
            continue

        cleaned = clean_ecom_title(title, brand)
        if len(cleaned) < 2 or cleaned in seen_texts:
            if scanned >= MAX_SCAN:
                break
            continue

        seen_texts.add(cleaned)
        buckets[mapped].append({
            "type": 0,
            "category": mapped[0],
            "subCategory": mapped[1],
            "text": cleaned,
            "origin": "kuaisearch_2025",
        })
        kept += 1

        if scanned % 50000 == 0:
            print(f"  scanned={scanned}, kept={kept}, subcats={len(buckets)}, elapsed={time.time()-t0:.1f}s")
        if scanned >= MAX_SCAN:
            break

    r.close()

    records = []
    for k in sorted(buckets.keys()):
        records.extend(buckets[k])

    with open(OUT_PATH, "w", encoding="utf-8") as f:
        json.dump(records, f, ensure_ascii=False)

    print(f"Done in {time.time()-t0:.1f}s! scanned={scanned}, kept={len(records)} across {len(buckets)} subcategories.")
    for k in sorted(buckets.keys()):
        print(f"  {k[0]}/{k[1]}: {len(buckets[k])}")


if __name__ == "__main__":
    main()
