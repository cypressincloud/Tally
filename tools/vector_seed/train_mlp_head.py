# -*- coding: utf-8 -*-
"""
PC 端训练轻量分类头 (512 -> hidden -> numClasses) 并导出移动端二进制模型：
  app/src/main/assets/vector/preset_head_v1.bin (~475 KB float16)

训练数据：
  1. kuaisearch_aligned_2026.json (2025/2026 快手电商真实中文商品标题，约 2.5~3.5 万条)
  2. seed_corpus_2026.json        (2024-2026 线下生活消费 + 品牌 + 收入全类目语料，约 3,700 条)
  3. 宽泛无语义支付噪声样本       (__REJECT__ 拒识类，防误判)

特征提取：
  100% 复用项目内 bge-small-zh-v1.5-int8.onnx 与 TextNormalizer，确保与手机端向量空间 1:1 一致。
"""

import json
import math
import os
import struct
import time
from collections import defaultdict
import numpy as np

from build_seed_pack import (
    ROOT_DIR, TOOLS_DIR, MODEL_PATH, VOCAB_PATH, CORPUS_PATH, EVAL_PATH,
    BgeEmbedderPy, clean_text
)

KUAI_PATH = os.path.join(TOOLS_DIR, "kuaisearch_aligned_2026.json")
OUT_HEAD_BIN = os.path.join(ROOT_DIR, "app", "src", "main", "assets", "vector", "preset_head_v1.bin")
REPORT_PATH = os.path.join(TOOLS_DIR, "head_report.json")
CACHE_PATH = os.path.join(TOOLS_DIR, "emb_cache_v1.npz")

REJECT_CAT = "__REJECT__"

# 宽泛无语义支付噪声样本（用于训练 __REJECT__ 拒识类）
REJECT_SAMPLES = [
    "微信支付", "支付宝", "支付宝支付", "个人转账", "微信转账", "支付宝转账", "扫二维码付款",
    "二维码收款", "二维码付款", "群收款", "淘宝订单", "京东订单", "拼多多订单", "美团订单",
    "抖音订单", "淘宝购物", "京东购物", "拼多多购物", "消费支出", "商品付款", "商户收款",
    "在线支付", "快捷支付", "银联消费", "云闪付消费", "生活缴费", "零钱支付", "零钱通",
    "花呗付款", "花呗消费", "白条支付", "白条消费", "信用卡消费", "信用卡还款", "扫码支付",
    "扫码付款", "收款码", "付款码", "订单编号", "交易流水", "测试文本", "临时记录", "消费",
    "付款", "支付", "转账", "订单", "账单", "商品", "收款", "支出", "收入", "记一笔",
    "未知商户", "其他消费", "日常消费", "普通消费", "线上消费", "线下消费", "门店消费",
    "微信红包支付", "云闪付", "Apple Pay", "华为钱包支付", "小米钱包支付",
]


def load_or_encode(embedder: BgeEmbedderPy, texts):
    """带磁盘缓存的批量编码，重复调参只需几秒。"""
    unique = list(dict.fromkeys(texts))
    cache = {}
    if os.path.exists(CACHE_PATH):
        try:
            z = np.load(CACHE_PATH, allow_pickle=True)
            k_arr = z["keys"]
            v_arr = z["vecs"]
            for k, v in zip(k_arr, v_arr):
                cache[str(k)] = v
        except Exception:
            cache = {}

    missing = [t for t in unique if t not in cache]
    if missing:
        print(f"Encoding {len(missing)} new unique texts (cached={len(unique)-len(missing)})...")
        t0 = time.time()
        chunk = 1024
        for i in range(0, len(missing), chunk):
            part = missing[i:i + chunk]
            embs = embedder.embed_batch(part, batch_size=64)
            for t, v in zip(part, embs):
                cache[t] = v.astype(np.float16)
            if (i + chunk) % 4096 == 0 or i + chunk >= len(missing):
                print(f"  encoded {min(i+chunk, len(missing))}/{len(missing)} ({time.time()-t0:.1f}s)")
        # 更新缓存
        all_k = np.array(list(cache.keys()), dtype=object)
        all_v = np.stack([cache[k] for k in cache.keys()], axis=0).astype(np.float16)
        np.savez(CACHE_PATH, keys=all_k, vecs=all_v)

    return np.stack([cache[t].astype(np.float32) for t in texts], axis=0)


def softmax(logits):
    m = np.max(logits, axis=1, keepdims=True)
    e = np.exp(logits - m)
    return e / np.sum(e, axis=1, keepdims=True)


class NumpyMLP:
    """2层向量化 MLP: 512 -> hidden -> C (ReLU + Dropout + AdamW + Label Smoothing)"""

    def __init__(self, in_dim, hidden_dim, num_classes, seed=42):
        rng = np.random.default_rng(seed)
        # He initialization
        self.W1 = (rng.standard_normal((hidden_dim, in_dim)) * math.sqrt(2.0 / in_dim)).astype(np.float32)
        self.b1 = np.zeros((hidden_dim,), dtype=np.float32)
        self.W2 = (rng.standard_normal((num_classes, hidden_dim)) * math.sqrt(1.0 / hidden_dim)).astype(np.float32)
        self.b2 = np.zeros((num_classes,), dtype=np.float32)
        self.temperature = 1.0

    def forward_logits(self, X):
        h = np.maximum(0.0, X @ self.W1.T + self.b1)
        return h @ self.W2.T + self.b2

    def predict_proba(self, X):
        return softmax(self.forward_logits(X) / self.temperature)

    def fit(self, X_train, y_train, sample_weights, X_val, y_val,
            epochs=28, batch_size=256, lr=3e-3, wd=1e-3, dropout=0.25, label_smooth=0.05, seed=42):
        rng = np.random.default_rng(seed)
        N, D = X_train.shape
        C = self.W2.shape[0]
        params = [self.W1, self.b1, self.W2, self.b2]
        m = [np.zeros_like(p) for p in params]
        v = [np.zeros_like(p) for p in params]
        step = 0
        best_val_loss = 1e9
        best_state = None

        # 采样概率按 sample_weights 归一化，确保小类（线下消费/收入）和大类（电商商品）均衡学习
        probs = sample_weights / np.sum(sample_weights)
        steps_per_epoch = max(30, min(400, int(math.ceil(N / batch_size))))
        total_steps = epochs * steps_per_epoch

        for ep in range(1, epochs + 1):
            ep_loss = 0.0
            for _ in range(steps_per_epoch):
                step += 1
                idx = rng.choice(N, size=batch_size, replace=True, p=probs)
                xb = X_train[idx]
                yb = y_train[idx]

                # Cosine LR schedule
                cur_lr = lr * 0.5 * (1.0 + math.cos(math.pi * step / total_steps))
                cur_lr = max(cur_lr, lr * 0.03)

                # Forward with Dropout
                z1 = xb @ self.W1.T + self.b1
                h1 = np.maximum(0.0, z1)
                if dropout > 0.0:
                    mask = (rng.random(h1.shape) >= dropout).astype(np.float32) / (1.0 - dropout)
                    h1_drop = h1 * mask
                else:
                    mask = None
                    h1_drop = h1
                logits = h1_drop @ self.W2.T + self.b2
                p = softmax(logits)

                # Label smoothing target
                target = np.full((batch_size, C), label_smooth / C, dtype=np.float32)
                target[np.arange(batch_size), yb] += (1.0 - label_smooth)

                loss = -np.mean(np.sum(target * np.log(np.clip(p, 1e-9, 1.0)), axis=1))
                ep_loss += loss

                # Backward
                dlogits = (p - target) / batch_size
                gW2 = dlogits.T @ h1_drop
                gb2 = np.sum(dlogits, axis=0)
                dh1 = dlogits @ self.W2
                if mask is not None:
                    dh1 *= mask
                dz1 = dh1 * (z1 > 0.0)
                gW1 = dz1.T @ xb
                gb1 = np.sum(dz1, axis=0)

                grads = [gW1, gb1, gW2, gb2]
                b1_a, b2_a, eps = 0.9, 0.999, 1e-8
                bc1 = 1.0 - b1_a ** step
                bc2 = 1.0 - b2_a ** step
                for i, (param, g) in enumerate(zip(params, grads)):
                    # AdamW decoupled weight decay on matrices only
                    if param.ndim == 2:
                        param *= (1.0 - cur_lr * wd)
                    m[i] = b1_a * m[i] + (1.0 - b1_a) * g
                    v[i] = b2_a * v[i] + (1.0 - b2_a) * (g * g)
                    m_hat = m[i] / bc1
                    v_hat = v[i] / bc2
                    param -= cur_lr * m_hat / (np.sqrt(v_hat) + eps)

            # Eval on val
            val_logits = self.forward_logits(X_val)
            val_p = softmax(val_logits)
            val_loss = -float(np.mean(np.log(np.clip(val_p[np.arange(len(y_val)), y_val], 1e-9, 1.0))))
            val_acc = float(np.mean(np.argmax(val_logits, axis=1) == y_val))
            if val_loss < best_val_loss:
                best_val_loss = val_loss
                best_state = [self.W1.copy(), self.b1.copy(), self.W2.copy(), self.b2.copy()]
            if ep == 1 or ep % 5 == 0 or ep == epochs:
                print(f"  Epoch {ep:2d}/{epochs} | train_loss={ep_loss/steps_per_epoch:.4f} | val_loss={val_loss:.4f} | val_sub_acc={val_acc:.4f}")

        if best_state is not None:
            self.W1, self.b1, self.W2, self.b2 = best_state

        # Temperature scaling calibration on validation set
        val_logits = self.forward_logits(X_val)
        best_T, best_nll = 1.0, 1e9
        for T in np.linspace(0.6, 2.5, 39):
            vp = softmax(val_logits / T)
            nll = -float(np.mean(np.log(np.clip(vp[np.arange(len(y_val)), y_val], 1e-9, 1.0))))
            if nll < best_nll:
                best_nll = nll
                best_T = float(T)
        self.temperature = best_T
        print(f"  Calibrated temperature T={self.temperature:.3f} (val_nll={best_nll:.4f})")


def build_dataset_for_type(tx_type, seed_records, kuai_records):
    """合并 seed_corpus + kuaisearch + 拒识样本，构造均衡训练集与验证集。"""
    items = []
    for r in seed_records:
        if r["type"] == tx_type:
            txt = clean_text(r["text"])
            if len(txt) >= 2:
                items.append((r["category"], r["subCategory"], txt, "seed"))
    if tx_type == 0:
        for r in kuai_records:
            txt = clean_text(r["text"])
            if len(txt) >= 2:
                items.append((r["category"], r["subCategory"], txt, "kuai"))

    # 加入 __REJECT__ 拒识类
    for neg in REJECT_SAMPLES:
        txt = clean_text(neg)
        if len(txt) >= 2:
            items.append((REJECT_CAT, "", txt, "reject"))

    # 构建类别映射（0 固定为 __REJECT__）
    label_set = sorted({(c, s) for c, s, _, _ in items if c != REJECT_CAT})
    labels = [(REJECT_CAT, "")] + label_set
    label2id = {lbl: i for i, lbl in enumerate(labels)}

    # 分层拆分：KuaiSearch 留 10% 做独立验证；seed 样本全部进训练，同时抽小部分做验证监控
    rng = np.random.default_rng(2026)
    by_lbl_kuai = defaultdict(list)
    train_data = []
    val_data = []
    for c, s, txt, src in items:
        cid = label2id[(c, s)]
        if src == "kuai":
            by_lbl_kuai[cid].append((txt, cid, src))
        else:
            train_data.append((txt, cid, src))

    for cid, arr in by_lbl_kuai.items():
        rng.shuffle(arr)
        n_val = max(1, int(len(arr) * 0.10))
        val_data.extend(arr[:n_val])
        train_data.extend(arr[n_val:])

    # 如果 val_data 太小（例如收入类没有 KuaiSearch），从 train_data 抽 15% 仅用于监控
    if len(val_data) < 50:
        idx = np.arange(len(train_data))
        rng.shuffle(idx)
        n_val = max(20, int(len(train_data) * 0.15))
        val_data = [train_data[i] for i in idx[:n_val]]

    return labels, train_data, val_data


def predict_hierarchical(mlp: NumpyMLP, labels, q_vec, p_cat_thresh=0.55, p_sub_thresh=0.38):
    """复刻手机端层级概率聚合推理逻辑。"""
    probs = mlp.predict_proba(q_vec[None, :])[0]
    if probs[0] >= 0.35:  # __REJECT__
        return None
    cat_probs = defaultdict(float)
    best_sub_for_cat = {}
    for i in range(1, len(labels)):
        c, s = labels[i]
        pi = float(probs[i])
        cat_probs[c] += pi
        if c not in best_sub_for_cat or pi > best_sub_for_cat[c][1]:
            best_sub_for_cat[c] = (s, pi)
    best_cat, best_cat_p = max(cat_probs.items(), key=lambda x: x[1])
    if best_cat_p < p_cat_thresh:
        return None
    sub, sub_p = best_sub_for_cat[best_cat]
    if sub_p < p_sub_thresh and sub_p < 0.65 * best_cat_p:
        sub = ""
    return (best_cat, sub, best_cat_p, sub_p)


def export_head_bin(out_path, heads):
    """导出紧凑二进制格式 BGHD v1 (float16 权重)。"""
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "wb") as f:
        f.write(b"BGHD")
        f.write(struct.pack("<HH", 1, len(heads)))
        for tx_type, labels, mlp in heads:
            hidden_dim, in_dim = mlp.W1.shape
            num_classes = mlp.W2.shape[0]
            f.write(struct.pack("<BHHHf", tx_type, in_dim, hidden_dim, num_classes, float(mlp.temperature)))
            for cat, sub in labels:
                cb = cat.encode("utf-8")
                sb = sub.encode("utf-8")
                f.write(struct.pack("<HH", len(cb), len(sb)))
                f.write(cb)
                f.write(sb)
            f.write(mlp.W1.astype("<f2").tobytes())
            f.write(mlp.b1.astype("<f2").tobytes())
            f.write(mlp.W2.astype("<f2").tobytes())
            f.write(mlp.b2.astype("<f2").tobytes())
    return os.path.getsize(out_path)


def main():
    t0 = time.time()
    with open(CORPUS_PATH, "r", encoding="utf-8") as f:
        seed_records = json.load(f)
    with open(KUAI_PATH, "r", encoding="utf-8") as f:
        kuai_records = json.load(f)
    with open(EVAL_PATH, "r", encoding="utf-8") as f:
        eval_data = json.load(f)

    print(f"Loaded seed_corpus={len(seed_records)}, kuaisearch={len(kuai_records)}")
    embedder = BgeEmbedderPy(MODEL_PATH, VOCAB_PATH)

    heads = []
    report = {"seed_count": len(seed_records), "kuaisearch_count": len(kuai_records)}

    for tx_type, hidden_dim, epochs in [(0, 256, 30), (1, 128, 35)]:
        name = "expense" if tx_type == 0 else "income"
        print(f"\n========== Training {name} head (hidden={hidden_dim}) ==========")
        labels, train_data, val_data = build_dataset_for_type(tx_type, seed_records, kuai_records)
        print(f"  classes={len(labels)} (incl. __REJECT__), train={len(train_data)}, val={len(val_data)}")

        tr_texts = [x[0] for x in train_data]
        tr_y = np.array([x[1] for x in train_data], dtype=np.int64)
        va_texts = [x[0] for x in val_data]
        va_y = np.array([x[1] for x in val_data], dtype=np.int64)

        X_tr = load_or_encode(embedder, tr_texts)
        X_va = load_or_encode(embedder, va_texts)

        # 类别均衡采样权重：每个类总权重按 1 / (count ^ 0.72) 平滑，同时给 seed 线下核心词 1.8x 权重
        counts = np.bincount(tr_y, minlength=len(labels)).astype(np.float32)
        w = np.zeros(len(tr_y), dtype=np.float32)
        for i, (_, cid, src) in enumerate(train_data):
            base_w = 1.0 / (max(1.0, counts[cid]) ** 0.72)
            if src == "seed":
                base_w *= 2.8
            elif src == "reject":
                base_w *= 0.75
            w[i] = base_w

        mlp = NumpyMLP(512, hidden_dim, len(labels), seed=42 + tx_type)
        mlp.fit(X_tr, tr_y, w, X_va, va_y, epochs=epochs, batch_size=256, lr=3.5e-3, wd=1e-3, dropout=0.25)

        # 在 KuaiSearch 未见商品验证集上统计一级/二级准确率
        if tx_type == 0:
            p_ok = s_ok = hit = 0
            for i in range(len(va_y)):
                true_c, true_s = labels[va_y[i]]
                pred = predict_hierarchical(mlp, labels, X_va[i])
                if pred is not None:
                    hit += 1
                    if pred[0] == true_c:
                        p_ok += 1
                        if pred[1] == true_s:
                            s_ok += 1
            report["kuaisearch_unseen_val"] = {
                "total": len(va_y),
                "hit_rate": round(hit / len(va_y), 4),
                "parent_acc_on_hit": round(p_ok / max(1, hit), 4),
                "parent_acc_overall": round(p_ok / len(va_y), 4),
                "sub_acc_overall": round(s_ok / len(va_y), 4),
            }
            print("  KuaiSearch unseen val:", report["kuaisearch_unseen_val"])

        heads.append((tx_type, labels, mlp))

    # 离线评测：独立 eval_set_2026.json (正样本 + 负样本拒识)
    head_map = {t: (lbls, m) for t, lbls, m in heads}
    pos_texts = [clean_text(x["text"]) for x in eval_data["positive"]]
    pos_vecs = load_or_encode(embedder, pos_texts)
    pos_hit = pos_p_ok = pos_s_ok = 0
    misses = []
    for x, q in zip(eval_data["positive"], pos_vecs):
        lbls, m = head_map[x["type"]]
        pred = predict_hierarchical(m, lbls, q)
        if pred is not None:
            pos_hit += 1
            if pred[0] == x["category"]:
                pos_p_ok += 1
                if pred[1] == x["subCategory"]:
                    pos_s_ok += 1
                else:
                    misses.append((x["text"], f"{x['category']}/{x['subCategory']}", f"{pred[0]}/{pred[1]} ({pred[2]:.2f}/{pred[3]:.2f})"))
            else:
                misses.append((x["text"], f"{x['category']}/{x['subCategory']}", f"{pred[0]}/{pred[1]} ({pred[2]:.2f}/{pred[3]:.2f})"))
        else:
            misses.append((x["text"], f"{x['category']}/{x['subCategory']}", "REJECTED"))

    neg_texts = [clean_text(x["text"]) for x in eval_data["negative"]]
    neg_vecs = load_or_encode(embedder, neg_texts)
    neg_rej = 0
    neg_fp = []
    lbls0, m0 = head_map[0]
    for x, q in zip(eval_data["negative"], neg_vecs):
        pred = predict_hierarchical(m0, lbls0, q)
        if pred is None:
            neg_rej += 1
        else:
            neg_fp.append((x["text"], pred[0], pred[1], round(pred[2], 3)))

    size_bytes = export_head_bin(OUT_HEAD_BIN, heads)
    report["bin_size_kb"] = round(size_bytes / 1024.0, 1)
    report["elapsed_sec"] = round(time.time() - t0, 1)
    report["eval_set_2026"] = {
        "pos_total": len(eval_data["positive"]),
        "pos_hit_rate": round(pos_hit / len(eval_data["positive"]), 4),
        "parent_acc": round(pos_p_ok / len(eval_data["positive"]), 4),
        "sub_acc": round(pos_s_ok / len(eval_data["positive"]), 4),
        "neg_total": len(eval_data["negative"]),
        "neg_reject_rate": round(neg_rej / len(eval_data["negative"]), 4),
        "misses_sample": misses[:15],
        "neg_fp": neg_fp,
    }

    with open(REPORT_PATH, "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)

    print(f"\nExported {OUT_HEAD_BIN} ({report['bin_size_kb']} KB) in {report['elapsed_sec']}s")
    print(json.dumps(report["eval_set_2026"], ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
