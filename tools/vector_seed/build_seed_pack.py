# -*- coding: utf-8 -*-
"""
离线向量建模、清洗、评测与二进制导出脚本。

1:1 复刻 Android 端：
  - TextNormalizer.java (文本清洗)
  - BgeTokenizer.java   (WordPiece 分词)
  - BgeEmbedder.java    (bge-small-zh-v1.5-int8.onnx -> [CLS] -> L2 归一化)
  - VectorCodec.java    (float16 小端编码)
  - CategoryPredictor.java (层级联合打分评测)

运行：
  python tools/vector_seed/build_seed_pack.py
"""

import json
import math
import os
import re
import struct
import time
from collections import defaultdict

import numpy as np
import onnxruntime as ort

ROOT_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
TOOLS_DIR = os.path.dirname(os.path.abspath(__file__))
MODEL_PATH = os.path.join(ROOT_DIR, "app", "src", "main", "assets", "vector", "bge-small-zh-v1.5-int8.onnx")
VOCAB_PATH = os.path.join(ROOT_DIR, "app", "src", "main", "assets", "vector", "vocab.txt")
CORPUS_PATH = os.path.join(TOOLS_DIR, "seed_corpus_2026.json")
EVAL_PATH = os.path.join(TOOLS_DIR, "eval_set_2026.json")
OUT_BIN_PATH = os.path.join(ROOT_DIR, "app", "src", "main", "assets", "vector", "preset_seeds_v1.bin")
REPORT_PATH = os.path.join(TOOLS_DIR, "build_report.json")

# ---------------- 1. 复刻 TextNormalizer.java ----------------
TIME_PREFIX = re.compile(r"^\s*(?:\d{1,2}-\d{1,2}\s+\d{1,2}:\d{1,2}|\d{4}年\d{1,2}月\d{1,2}日)\s*")
SOURCE_MARK = re.compile(r"^(auto|shortcut|manual)\b\s*", re.IGNORECASE)
AMOUNT = re.compile(r"[-+]?\d+(?:\.\d+)?\s*元|[¥￥]\s*\d+(?:\.\d+)?")
ORDER_NO = re.compile(r"(?:订单号|交易单号|商家订单号|商户订单号)\s*[:：]?\s*[A-Za-z0-9]{6,}")
TAIL_NO = re.compile(r"尾号\s*\d{4}")
LONG_DIGITS = re.compile(r"\d{15,}")
PHONE = re.compile(r"1[3-9]\d{9}")

TEMPLATE_WORDS = [
    "支付成功", "付款成功", "交易成功", "支付完成", "付款完成",
    "付款方式", "支付方式", "账单详情", "交易详情", "交易记录",
    "商家订单号", "商户订单号", "交易订单号", "订单号",
    "商品说明", "收款方", "付款方", "当前状态",
    "已存入零钱", "对方已收钱", "对方已收款",
    "支付时间", "创建时间", "交易时间", "到账时间",
    "支付金额", "实付金额", "合计", "小计",
    "银行卡", "储蓄卡", "信用卡", "余额", "零钱",
]


def to_half_width(s: str) -> str:
    out = []
    for ch in s:
        code = ord(ch)
        if code == 0x3000:
            out.append(" ")
        elif 0xFF00 < code < 0xFF5F:
            out.append(chr(code - 0xFEE0))
        else:
            out.append(ch)
    return "".join(out)


def is_keep(ch: str) -> bool:
    code = ord(ch)
    if 0x4E00 <= code <= 0x9FFF:
        return True
    if "a" <= ch <= "z" or "A" <= ch <= "Z" or "0" <= ch <= "9":
        return True
    return ch in ("-", "_", "*")


def clean_text(raw: str) -> str:
    if not raw:
        return ""
    s = TIME_PREFIX.sub("", raw, count=1)
    s = SOURCE_MARK.sub("", s, count=1)
    s = PHONE.sub("***", s)
    s = ORDER_NO.sub(" ", s)
    s = AMOUNT.sub(" ", s)
    s = TAIL_NO.sub(" ", s)
    s = LONG_DIGITS.sub(" ", s)
    s = to_half_width(s)
    for w in TEMPLATE_WORDS:
        if w in s:
            s = s.replace(w, " ")
    s = "".join(ch if is_keep(ch) else " " for ch in s)
    out = re.sub(r"\s+", " ", s).strip()
    if len(out) > 64:
        out = out[:64].strip()
    return out


# ---------------- 2. 复刻 BgeTokenizer.java ----------------
class BgeTokenizerPy:
    def __init__(self, vocab_path: str):
        self.vocab = {}
        with open(vocab_path, "r", encoding="utf-8") as f:
            for idx, line in enumerate(f):
                self.vocab[line.strip()] = idx
        self.id_pad = self.vocab.get("[PAD]", 0)
        self.id_unk = self.vocab.get("[UNK]", 100)
        self.id_cls = self.vocab.get("[CLS]", 101)
        self.id_sep = self.vocab.get("[SEP]", 102)

    @staticmethod
    def _is_cjk(cp: int) -> bool:
        return (
            (0x4E00 <= cp <= 0x9FFF)
            or (0x3400 <= cp <= 0x4DBF)
            or (0x20000 <= cp <= 0x2A6DF)
            or (0xF900 <= cp <= 0xFAFF)
        )

    @staticmethod
    def _is_punct(cp: int) -> bool:
        return (
            (33 <= cp <= 47)
            or (58 <= cp <= 64)
            or (91 <= cp <= 96)
            or (123 <= cp <= 126)
        )

    def _basic_tokenize(self, text: str):
        out = []
        cur = []
        for ch in text:
            cp = ord(ch)
            if ch in (" ", "\t", "\n", "\r"):
                if cur:
                    out.append("".join(cur))
                    cur.clear()
            elif self._is_cjk(cp) or self._is_punct(cp):
                if cur:
                    out.append("".join(cur))
                    cur.clear()
                out.append(ch)
            else:
                cur.append(ch.lower())
        if cur:
            out.append("".join(cur))
        return out

    def _wordpiece(self, word: str):
        if not word:
            return []
        if len(word) > 100:
            return [self.id_unk]
        start = 0
        buf = []
        while start < len(word):
            end = len(word)
            hit = None
            while start < end:
                sub = word[start:end]
                if start > 0:
                    sub = "##" + sub
                if sub in self.vocab:
                    hit = self.vocab[sub]
                    break
                end -= 1
            if hit is None:
                return [self.id_unk]
            buf.append(hit)
            start = end
        return buf

    def encode(self, text: str, max_len: int = 128):
        ids = [self.id_cls]
        if text:
            for w in self._basic_tokenize(text):
                for tid in self._wordpiece(w):
                    if len(ids) >= max_len - 1:
                        break
                    ids.append(tid)
                if len(ids) >= max_len - 1:
                    break
        ids.append(self.id_sep)
        return ids


# ---------------- 3. 批量 ONNX 推理 ----------------
class BgeEmbedderPy:
    def __init__(self, model_path: str, vocab_path: str):
        self.tok = BgeTokenizerPy(vocab_path)
        sess_opts = ort.SessionOptions()
        sess_opts.intra_op_num_threads = max(1, os.cpu_count() or 4)
        self.sess = ort.InferenceSession(model_path, sess_opts, providers=["CPUExecutionProvider"])
        self.input_names = {i.name for i in self.sess.get_inputs()}

    def embed_batch(self, texts, batch_size=64) -> np.ndarray:
        all_vecs = []
        for i in range(0, len(texts), batch_size):
            batch = texts[i : i + batch_size]
            encoded = [self.tok.encode(t, 128) for t in batch]
            max_l = max(len(e) for e in encoded)
            bsz = len(batch)
            input_ids = np.full((bsz, max_l), self.tok.id_pad, dtype=np.int64)
            attn_mask = np.zeros((bsz, max_l), dtype=np.int64)
            token_types = np.zeros((bsz, max_l), dtype=np.int64)
            for j, seq in enumerate(encoded):
                l = len(seq)
                input_ids[j, :l] = seq
                attn_mask[j, :l] = 1
            feeds = {}
            if "input_ids" in self.input_names:
                feeds["input_ids"] = input_ids
            if "attention_mask" in self.input_names:
                feeds["attention_mask"] = attn_mask
            if "token_type_ids" in self.input_names:
                feeds["token_type_ids"] = token_types
            out = self.sess.run(None, feeds)[0]
            # [B, L, D] -> [CLS] at index 0
            cls = out[:, 0, :].astype(np.float32) if out.ndim == 3 else out.astype(np.float32)
            norms = np.linalg.norm(cls, axis=1, keepdims=True)
            norms = np.maximum(norms, 1e-12)
            cls = cls / norms
            all_vecs.append(cls)
        return np.vstack(all_vecs) if all_vecs else np.zeros((0, 512), dtype=np.float32)


# ---------------- 4. 语义去重 + 跨类冲突清洗 ----------------
def clean_and_dedup(records, vecs, dedup_sim=0.955, margin_min=-0.04):
    # Step A: 同 (type, cat, sub) 内语义去重
    groups = defaultdict(list)
    for idx, r in enumerate(records):
        groups[(r["type"], r["category"], r["subCategory"])].append(idx)

    kept_indices = []
    dedup_dropped = 0
    for key, idxs in groups.items():
        local_kept = []
        for i in idxs:
            v = vecs[i]
            is_dup = False
            for k in local_kept:
                if float(np.dot(v, vecs[k])) >= dedup_sim:
                    is_dup = True
                    break
            if is_dup:
                dedup_dropped += 1
            else:
                local_kept.append(i)
        kept_indices.extend(local_kept)

    # Step B: 计算每个 (type, cat) 质心，剔除明显跨类误标/强冲突样本
    cat_vecs = defaultdict(list)
    for i in kept_indices:
        r = records[i]
        cat_vecs[(r["type"], r["category"])].append(vecs[i])

    centroids = {}
    for key, vlist in cat_vecs.items():
        c = np.mean(np.stack(vlist, axis=0), axis=0)
        c /= max(float(np.linalg.norm(c)), 1e-12)
        centroids[key] = c

    final_indices = []
    conflict_dropped = []
    for i in kept_indices:
        r = records[i]
        t, cat = r["type"], r["category"]
        own_sim = float(np.dot(vecs[i], centroids[(t, cat)]))
        best_other_sim = -1.0
        best_other_cat = ""
        for (ct, ccat), cvec in centroids.items():
            if ct == t and ccat != cat:
                sim = float(np.dot(vecs[i], cvec))
                if sim > best_other_sim:
                    best_other_sim = sim
                    best_other_cat = ccat
        # 仅在明显更偏向异类且属于变体或长句时剔除；核心短品牌词保留宽松容差
        margin = own_sim - best_other_sim
        if margin < margin_min and r.get("origin") == "variant":
            conflict_dropped.append((r["text"], cat, best_other_cat, round(margin, 3)))
        else:
            final_indices.append(i)

    return final_indices, dedup_dropped, conflict_dropped


# ---------------- 5. 离线评测（复刻 CategoryPredictor.decide） ----------------
def evaluate(embedder, seed_records, seed_vecs_f16, eval_data):
    # 按 type 分组
    by_type = {0: [], 1: []}
    for i, r in enumerate(seed_records):
        by_type[r["type"]].append((r["category"], r["subCategory"], seed_vecs_f16[i].astype(np.float32)))

    # 计算 (type, cat) 锚点与 (type, cat, sub) 锚点
    parent_anchors = {}
    sub_anchors = {}
    for t in (0, 1):
        cats = sorted({r["category"] for r in seed_records if r["type"] == t})
        if cats:
            p_vecs = embedder.embed_batch(cats)
            for c, v in zip(cats, p_vecs):
                parent_anchors[(t, c)] = v
        pairs = sorted({(r["category"], r["subCategory"]) for r in seed_records if r["type"] == t and r["subCategory"]})
        if pairs:
            s_texts = [f"{c} {s}" for c, s in pairs]
            s_vecs = embedder.embed_batch(s_texts)
            for (c, s), v in zip(pairs, s_vecs):
                sub_anchors[(t, c, s)] = v

    # 预构建矩阵加速评测
    mats = {}
    meta = {}
    for t in (0, 1):
        items = by_type[t]
        mats[t] = np.stack([x[2] for x in items], axis=0)
        meta[t] = [(x[0], x[1]) for x in items]

    def predict_one(raw_text, t, t_high=0.52, t_low=0.40, sub_high=0.50, sub_low=0.42, gamma=0.25, alpha=0.35, seed_weight=0.80):
        core = clean_text(raw_text)
        if len(core) < 2:
            return None
        q = embedder.embed_batch([core])[0]
        sims = np.maximum(0.0, mats[t] @ q)
        scores = sims * sims * seed_weight

        pair_score = {}
        pair_count = defaultdict(int)
        for (c, s), sc in zip(meta[t], scores):
            key = (c, s)
            if key not in pair_score or sc > pair_score[key]:
                pair_score[key] = float(sc)
            pair_count[key] += 1

        cats = sorted({c for (c, _) in meta[t]})
        best_cat, best_cat_score = None, -1.0
        second_cat_score = -1.0
        for c in cats:
            p_sample = max((sc for (pc, _), sc in pair_score.items() if pc == c), default=0.0)
            p_anc = max(0.0, float(np.dot(parent_anchors[(t, c)], q)))
            final_p = gamma * p_anc + (1.0 - gamma) * p_sample
            if final_p > best_cat_score:
                second_cat_score = best_cat_score
                best_cat_score = final_p
                best_cat = c
            elif final_p > second_cat_score:
                second_cat_score = final_p

        cat_ok = (best_cat_score >= t_high) or (
            best_cat_score >= t_low and (best_cat_score - max(0.0, second_cat_score)) >= 0.05
        )
        if best_cat is None or not cat_ok:
            return None

        best_sub, best_sub_score = "", -1.0
        second_sub_score = -1.0
        for (pc, ps), sc in pair_score.items():
            if pc != best_cat or not ps:
                continue
            cnt = pair_count[(pc, ps)]
            beta = alpha * min(1.0, 3.0 / (1.0 + cnt))
            s_anc = max(0.0, float(np.dot(sub_anchors[(t, pc, ps)], q)))
            final_s = beta * s_anc + (1.0 - beta) * sc
            if 0 < cnt < 5:
                final_s *= 1.0 / math.sqrt(cnt)
            if final_s > best_sub_score:
                second_sub_score = best_sub_score
                best_sub_score = final_s
                best_sub = ps
            elif final_s > second_sub_score:
                second_sub_score = final_s

        sub_ok = (best_sub_score >= sub_high) or (
            best_sub_score >= sub_low and (best_sub_score - max(0.0, second_sub_score)) >= 0.04
        )
        if not sub_ok:
            best_sub = ""
        return best_cat, best_sub, best_cat_score, best_sub_score

    pos = eval_data["positive"]
    cat_ok = 0
    sub_ok = 0
    pos_hit = 0
    misses = []
    for item in pos:
        res = predict_one(item["text"], item["type"])
        if res is None:
            misses.append((item["text"], f"{item['category']}/{item['subCategory']}", "REJECTED"))
            continue
        pos_hit += 1
        pc, ps, psc, ssc = res
        if pc == item["category"]:
            cat_ok += 1
            if ps == item["subCategory"]:
                sub_ok += 1
            else:
                misses.append((item["text"], f"{item['category']}/{item['subCategory']}", f"{pc}/{ps} ({psc:.2f}/{ssc:.2f})"))
        else:
            misses.append((item["text"], f"{item['category']}/{item['subCategory']}", f"{pc}/{ps} ({psc:.2f})"))

    neg = eval_data["negative"]
    neg_rejected = 0
    neg_fp = []
    for item in neg:
        res = predict_one(item["text"], item["type"])
        if res is None:
            neg_rejected += 1
        else:
            neg_fp.append((item["text"], res[0], res[1], round(res[2], 3)))

    return {
        "pos_total": len(pos),
        "pos_hit_rate": round(pos_hit / max(1, len(pos)), 4),
        "parent_acc": round(cat_ok / max(1, len(pos)), 4),
        "sub_acc": round(sub_ok / max(1, len(pos)), 4),
        "neg_total": len(neg),
        "neg_reject_rate": round(neg_rejected / max(1, len(neg)), 4),
        "sample_misses": misses[:15],
        "neg_false_positives": neg_fp[:10],
    }


# ---------------- 6. 导出紧凑二进制包 preset_seeds_v1.bin ----------------
def export_binary(out_path: str, records, vecs_f16: np.ndarray):
    strings = []
    str_to_id = {}

    def intern(s: str) -> int:
        if s not in str_to_id:
            str_to_id[s] = len(strings)
            strings.append(s)
        return str_to_id[s]

    for r in records:
        intern(r["category"])
        intern(r["subCategory"])

    dim = vecs_f16.shape[1]
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "wb") as f:
        # Header: Magic(4) + Version(u16) + Dim(u16) + StringCount(u16)
        f.write(b"BGSD")
        f.write(struct.pack("<HHH", 1, dim, len(strings)))
        for s in strings:
            b = s.encode("utf-8")
            f.write(struct.pack("<H", len(b)))
            f.write(b)
        # Records: Count(u32) + [type(u8), catIdx(u16), subIdx(u16), float16[dim]]
        f.write(struct.pack("<I", len(records)))
        for r, vec in zip(records, vecs_f16):
            f.write(struct.pack("<BHH", r["type"], str_to_id[r["category"]], str_to_id[r["subCategory"]]))
            f.write(vec.astype("<f2").tobytes())


def main():
    t0 = time.time()
    with open(CORPUS_PATH, "r", encoding="utf-8") as f:
        raw_records = json.load(f)
    with open(EVAL_PATH, "r", encoding="utf-8") as f:
        eval_data = json.load(f)

    # 清洗文本并过滤过短项
    cleaned_records = []
    seen_core = set()
    for r in raw_records:
        core = clean_text(r["text"])
        if len(core) < 2:
            continue
        key = (r["type"], r["category"], r["subCategory"], core)
        if key in seen_core:
            continue
        seen_core.add(key)
        r2 = dict(r)
        r2["core"] = core
        cleaned_records.append(r2)

    print(f"Loading ONNX model: {MODEL_PATH}")
    embedder = BgeEmbedderPy(MODEL_PATH, VOCAB_PATH)
    print(f"Encoding {len(cleaned_records)} seed samples...")
    vecs = embedder.embed_batch([r["core"] for r in cleaned_records], batch_size=64)

    final_idxs, dedup_dropped, conflict_dropped = clean_and_dedup(cleaned_records, vecs)
    final_records = [cleaned_records[i] for i in final_idxs]
    final_vecs_f16 = vecs[final_idxs].astype("<f2")

    export_binary(OUT_BIN_PATH, final_records, final_vecs_f16)
    bin_size_mb = os.path.getsize(OUT_BIN_PATH) / (1024 * 1024)

    print(f"Exported {OUT_BIN_PATH}: {len(final_records)} vectors, {bin_size_mb:.2f} MB "
          f"(dedup_dropped={dedup_dropped}, conflict_dropped={len(conflict_dropped)})")

    print("Running offline evaluation on held-out eval_set_2026.json...")
    eval_metrics = evaluate(embedder, final_records, final_vecs_f16, eval_data)
    report = {
        "total_raw": len(raw_records),
        "total_cleaned": len(cleaned_records),
        "final_exported": len(final_records),
        "dedup_dropped": dedup_dropped,
        "conflict_dropped": len(conflict_dropped),
        "bin_size_mb": round(bin_size_mb, 3),
        "elapsed_sec": round(time.time() - t0, 2),
        "eval": eval_metrics,
    }
    with open(REPORT_PATH, "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)

    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
