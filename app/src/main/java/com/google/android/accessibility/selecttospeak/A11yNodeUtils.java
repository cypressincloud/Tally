package com.google.android.accessibility.selecttospeak;

import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * 无障碍节点树遍历、文本抽取、应用名称映射与调试打印工具（从 SelectToSpeakService 拆分）。
 */
public final class A11yNodeUtils {

    private A11yNodeUtils() {}

    public static String getAppNameReadable(String packageName) {
        if (packageName == null) return "自动记账";
        String pkg = packageName.toLowerCase();
        if (pkg.contains("tencent.mm")) return "微信";
        if (pkg.contains("alipay")) return "支付宝";
        if (pkg.contains("taobao")) return "淘宝";
        if (pkg.equals("com.jingdong.app.mall")) return "京东";
        if (pkg.contains("pinduoduo")) return "拼多多";
        if (pkg.equals("com.ss.android.ugc.aweme")) return "抖音";
        if (pkg.contains("meituan")) return "美团";
        if (pkg.equals("com.aliyun.tongyi")) return "通义千问";
        if (pkg.equals("com.unionpay")) return "云闪付";
        if (pkg.equals("com.ss.android.ugc.lifeservices")) return "抖省省";
        return "自动记账";
    }

    public static String getTextOrDescription(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.getText() != null) return node.getText().toString();
        if (node.getContentDescription() != null) return node.getContentDescription().toString();
        return null;
    }

    public static String getAllTextFromNode(AccessibilityNodeInfo node) {
        if (node == null) return "";
        StringBuilder sb = new StringBuilder();
        String text = getTextOrDescription(node);
        if (text != null && !text.isEmpty()) {
            sb.append(text.trim());
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            sb.append(getAllTextFromNode(node.getChild(i)));
        }
        return sb.toString();
    }

    public static void flattenNodes(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> list) {
        if (node == null || list == null) return;
        list.add(node);
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            flattenNodes(node.getChild(i), list);
        }
    }

    public static void debugNodeTree(AccessibilityNodeInfo root, String expectedPackage, String logTag, String label) {
        if (root == null) return;
        if (root.getPackageName() == null || !expectedPackage.equals(root.getPackageName().toString())) {
            return;
        }
        Log.d(logTag, "========== 开始打印" + label + "节点树 ==========");
        printNodeRecursive(root, 0, logTag);
        Log.d(logTag, "========== 结束打印" + label + "节点树 ==========");
    }

    private static void printNodeRecursive(AccessibilityNodeInfo node, int depth, String logTag) {
        if (node == null) return;
        StringBuilder indent = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            indent.append("----");
        }
        String text = node.getText() != null ? node.getText().toString() : "null";
        String desc = node.getContentDescription() != null ? node.getContentDescription().toString() : "null";
        String className = node.getClassName() != null ? node.getClassName().toString() : "null";
        String viewId = node.getViewIdResourceName() != null ? node.getViewIdResourceName() : "null";
        if (!"null".equals(text) || !"null".equals(desc) || !"null".equals(viewId)) {
            Log.d(logTag, indent.toString()
                    + " Class: " + className.substring(className.lastIndexOf('.') + 1)
                    + " | Text: [" + text + "]"
                    + " | Desc: [" + desc + "]"
                    + " | ViewId: " + viewId);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            printNodeRecursive(node.getChild(i), depth + 1, logTag);
        }
    }
}
