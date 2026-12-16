package com.example.budgetapp.xposed;

import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * LSPosed / Xposed 模块统一入口
 */
public class XposedEntry implements IXposedHookLoadPackage {
    private static final String TAG = "BudgetAppXposed";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || lpparam.packageName == null) return;

        if (XiaoAiHookConfig.TARGET_BUDGET_PKG.equals(lpparam.packageName)) {
            hookSelfActivationCheck(lpparam);
            return;
        }

        if (XiaoAiHookConfig.TARGET_VOICEASSIST_PKG.equals(lpparam.packageName)
                && XiaoAiHookConfig.TARGET_VOICEASSIST_PKG.equals(lpparam.processName)) {
            VoiceAssistHook.init(lpparam);
            return;
        }

        if (XiaoAiHookConfig.TARGET_WALLET_PKG.equals(lpparam.packageName)
                && XiaoAiHookConfig.TARGET_WALLET_PKG.equals(lpparam.processName)) {
            WalletHook.init(lpparam);
            return;
        }

        if (MiuiHomeWidgetBlurHook.TARGET_MIUI_HOME_PKG.equals(lpparam.packageName)
                && MiuiHomeWidgetBlurHook.TARGET_MIUI_HOME_PKG.equals(lpparam.processName)) {
            MiuiHomeWidgetBlurHook.init(lpparam);
        }
    }

    private void hookSelfActivationCheck(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.example.budgetapp.xiaoai.XiaoAiHookConfig",
                    lpparam.classLoader,
                    "isModuleActive",
                    XC_MethodReplacement.returnConstant(Boolean.TRUE)
            );
            XposedBridge.log(TAG + ": self activation probe hooked");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": failed to hook self activation probe: " + t);
        }
    }
}
