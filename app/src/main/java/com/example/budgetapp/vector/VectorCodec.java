package com.example.budgetapp.vector;

/**
 * float16 编解码。
 *
 * 512 维 float32 = 2048 字节/条，float16 只要 1024 字节，
 * 20,000 条样本可省 20 MB，而相似度精度损失可忽略。
 *
 * 位运算实现参考 OpenJDK 的 FloatToHalf / HalfToFloat，避免手写舍入出错。
 */
public final class VectorCodec {

    private VectorCodec() {
    }

    public static byte[] encode(float[] vec) {
        if (vec == null) return new byte[0];
        byte[] out = new byte[vec.length * 2];
        for (int i = 0; i < vec.length; i++) {
            short h = floatToHalf(vec[i]);
            out[i * 2] = (byte) (h & 0xFF);
            out[i * 2 + 1] = (byte) ((h >>> 8) & 0xFF);
        }
        return out;
    }

    public static float[] decode(byte[] bytes) {
        if (bytes == null || bytes.length < 2) return new float[0];
        int n = bytes.length / 2;
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            int lo = bytes[i * 2] & 0xFF;
            int hi = bytes[i * 2 + 1] & 0xFF;
            out[i] = halfToFloat((short) ((hi << 8) | lo));
        }
        return out;
    }

    /** 维度：字节数 / 2 */
    public static int dimOf(byte[] bytes) {
        return bytes == null ? 0 : bytes.length / 2;
    }

    // ---------------- 位运算实现（Java 无内置 half） ----------------

    public static short floatToHalf(float f) {
        int fbits = Float.floatToIntBits(f);
        int sign = fbits >>> 16 & 0x8000;
        int val = (fbits & 0x7fffffff) + 0x1000;

        if (val >= 0x47800000) {
            if ((fbits & 0x7fffffff) >= 0x47800000) {
                if (val < 0x7f800000) {
                    return (short) (sign | 0x7c00);
                }
                return (short) (sign | 0x7c00 | (fbits & 0x007fffff) >>> 13);
            }
            return (short) (sign | 0x7bff);
        }
        if (val >= 0x38800000) {
            return (short) (sign | val - 0x38000000 >>> 13);
        }
        if (val < 0x33000000) {
            return (short) sign;
        }
        val = (fbits & 0x7fffffff) >>> 23;
        return (short) (sign | ((fbits & 0x7fffff | 0x800000)
                + (0x800000 >>> (val - 102)) >>> 126 - val));
    }

    public static float halfToFloat(short hbits) {
        int mant = hbits & 0x03ff;
        int exp = hbits & 0x7c00;

        if (exp == 0x7c00) {
            exp = 0x3fc00;
        } else if (exp != 0) {
            exp += 0x1c000;
            if (mant == 0 && exp > 0x1c400) {
                return Float.intBitsToFloat((hbits & 0x8000) << 16 | exp << 13 | 0x3ff);
            }
        } else if (mant != 0) {
            exp = 0x1c400;
            do {
                mant <<= 1;
                exp -= 0x400;
            } while ((mant & 0x400) == 0);
            mant &= 0x3ff;
        }
        return Float.intBitsToFloat((hbits & 0x8000) << 16 | (exp | mant) << 13);
    }
}
