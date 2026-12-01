package com.example.budgetapp.vector;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * BERT WordPiece 分词器。
 *
 * Android 上没有官方 HuggingFace tokenizer，这里按 BERT 的 BasicTokenizer +
 * WordPieceTokenizer 规则自行实现：
 *   - 中文按字切分
 *   - 英文/数字按空白与标点切分后做最长匹配 + "##" 续接
 */
public final class BgeTokenizer {

    private static final String TAG = "BgeTokenizer";

    private final Map<String, Integer> vocab = new HashMap<>();
    private int idPad = 0;
    private int idUnk = 100;
    private int idCls = 101;
    private int idSep = 102;
    private boolean loaded = false;

    public static final int MAX_LEN = 128;

    public BgeTokenizer(Context ctx) {
        load(ctx);
    }

    public boolean isLoaded() {
        return loaded;
    }

    private void load(Context ctx) {
        long t0 = System.currentTimeMillis();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(ctx.getAssets().open(VectorConfig.VOCAB_ASSET), "UTF-8"))) {
            String line;
            int idx = 0;
            while ((line = br.readLine()) != null) {
                vocab.put(line.trim(), idx);
                idx++;
            }
            Integer v;
            if ((v = vocab.get("[PAD]")) != null) idPad = v;
            if ((v = vocab.get("[UNK]")) != null) idUnk = v;
            if ((v = vocab.get("[CLS]")) != null) idCls = v;
            if ((v = vocab.get("[SEP]")) != null) idSep = v;
            loaded = !vocab.isEmpty();
            Log.i(TAG, "vocab loaded: " + vocab.size() + " tokens in "
                    + (System.currentTimeMillis() - t0) + "ms");
        } catch (Exception e) {
            Log.e(TAG, "load vocab failed", e);
            loaded = false;
        }
    }

    public int vocabSize() {
        return vocab.size();
    }

    /** 编码结果 */
    public static final class Encoding {
        public final long[] inputIds;
        public final long[] attentionMask;
        public final long[] tokenTypeIds;

        Encoding(long[] ids, long[] mask, long[] types) {
            this.inputIds = ids;
            this.attentionMask = mask;
            this.tokenTypeIds = types;
        }

        public int length() {
            return inputIds.length;
        }
    }

    public Encoding encode(String text, int maxLen) {
        List<Integer> ids = new ArrayList<>();
        ids.add(idCls);

        if (text != null && !text.isEmpty()) {
            for (String word : basicTokenize(text)) {
                for (int id : wordPiece(word)) {
                    if (ids.size() >= maxLen - 1) break;
                    ids.add(id);
                }
                if (ids.size() >= maxLen - 1) break;
            }
        }
        ids.add(idSep);

        int n = ids.size();
        long[] inputIds = new long[n];
        long[] mask = new long[n];
        long[] types = new long[n];
        for (int i = 0; i < n; i++) {
            inputIds[i] = ids.get(i);
            mask[i] = 1L;
            types[i] = 0L;
        }
        return new Encoding(inputIds, mask, types);
    }

    /** BERT BasicTokenizer 简化版 */
    private List<String> basicTokenize(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);

            if (cp == ' ' || cp == '\t' || cp == '\n' || cp == '\r') {
                flush(out, cur);
            } else if (isCjk(cp)) {
                flush(out, cur);
                out.add(new String(Character.toChars(cp)));
            } else if (isPunctuation(cp)) {
                flush(out, cur);
                out.add(new String(Character.toChars(cp)));
            } else {
                cur.appendCodePoint(Character.toLowerCase(cp));
            }
        }
        flush(out, cur);
        return out;
    }

    private void flush(List<String> out, StringBuilder cur) {
        if (cur.length() > 0) {
            out.add(cur.toString());
            cur.setLength(0);
        }
    }

    /** WordPiece 最长匹配 */
    private List<Integer> wordPiece(String word) {
        List<Integer> out = new ArrayList<>();
        if (word.isEmpty()) return out;
        if (word.length() > 100) {
            out.add(idUnk);
            return out;
        }

        int start = 0;
        List<Integer> buf = new ArrayList<>();
        while (start < word.length()) {
            int end = word.length();
            Integer hit = null;
            while (start < end) {
                String sub = word.substring(start, end);
                if (start > 0) sub = "##" + sub;
                Integer id = vocab.get(sub);
                if (id != null) {
                    hit = id;
                    break;
                }
                end--;
            }
            if (hit == null) {
                // 整词无法切分 → [UNK]
                buf.clear();
                buf.add(idUnk);
                return buf;
            }
            buf.add(hit);
            start = end;
        }
        out.addAll(buf);
        return out;
    }

    private static boolean isCjk(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF)
                || (cp >= 0x3400 && cp <= 0x4DBF)
                || (cp >= 0xF900 && cp <= 0xFAFF)
                || (cp >= 0x3040 && cp <= 0x30FF);
    }

    private static boolean isPunctuation(int cp) {
        if ((cp >= 33 && cp <= 47) || (cp >= 58 && cp <= 64)
                || (cp >= 91 && cp <= 96) || (cp >= 123 && cp <= 126)) {
            return true;
        }
        int type = Character.getType(cp);
        return type == Character.CONNECTOR_PUNCTUATION
                || type == Character.DASH_PUNCTUATION
                || type == Character.START_PUNCTUATION
                || type == Character.END_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION
                || type == Character.FINAL_QUOTE_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION;
    }
}
