package com.wxz.hnlauncherport.home;

import android.content.Context;
import android.content.pm.PackageInfo;

import com.wxz.hnlauncherport.Port;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;

/**
 * 解除荣耀的默认桌面锁定：
 *  1) PackageManagerShellCommand 的防刷机白名单（pm disable 被拒）；
 *  2) PackageManagerService.filterEnabledSettings 的禁用拦截；
 *  3) PreferredActivityHelper 的 AntiMal（恶意应用防护）拦截；
 *  4) RoleService / HwDeviceManager 的 MDM 换桌面拦截。
 *
 * 注意：system_server 内的 hook 不能同步读 Settings.Global（ContentResolver
 * 会触发 Provider 解析并回到 PackageManager，曾造成递归/卡死），因此由后台
 * 线程轮询开关并缓存到 volatile，hook 只读缓存。
 */
public final class HomeUnlockHooks {
    private static final String LAUNCHER_PKG = "com.hihonor.android.launcher";
    private static final String UTILS = "com.android.server.pm.HwPackageManagerServiceUtils";
    private static final String PMS_EX = "com.android.server.pm.HwPackageManagerServiceExImpl";
    private static final String HDM = "android.hdm.HwDeviceManager";
    private static final String HDM_IMPL = "hihonor.android.app.admin.HwDeviceManagerImpl";

    private static volatile boolean sEnabled;

    private static boolean on() {
        return sEnabled;
    }

    public static void install(ClassLoader cl) {
        startFlagWatcher();

        try {
            Class<?> utils = XposedHelpers.findClass(UTILS, cl);
            try {
                XposedHelpers.findAndHookMethod(utils, "isInAntiFillingWhiteList",
                        String.class, boolean.class, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (!on()) return;
                                Object pkg = param.args[0];
                                if (LAUNCHER_PKG.equals(pkg) || "app.lawnchair".equals(pkg)) {
                                    param.setResult(Boolean.FALSE);
                                }
                            }
                        });
            } catch (Throwable t) {
                Port.log("HomeUnlock isInAntiFillingWhiteList hook failed", t);
            }
        } catch (Throwable t) {
            Port.log("HomeUnlock find Utils failed", t);
        }

        try {
            Class<?> ex = XposedHelpers.findClass(PMS_EX, cl);
            try {
                XposedHelpers.findAndHookMethod(ex, "isNeedForbidShellFunc",
                        String.class, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (!on()) return;
                                if (LAUNCHER_PKG.equals(param.args[0])) {
                                    param.setResult(Boolean.FALSE);
                                }
                            }
                        });
            } catch (Throwable t) {
                Port.log("HomeUnlock isNeedForbidShellFunc hook failed", t);
            }
            try {
                XposedHelpers.findAndHookMethod(ex, "isAllowedSetHomeActivityForAntiMal",
                        PackageInfo.class, int.class, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (!on()) return;
                                param.setResult(Boolean.TRUE);
                            }
                        });
            } catch (Throwable t) {
                Port.log("HomeUnlock isAllowedSetHomeActivityForAntiMal hook failed", t);
            }
        } catch (Throwable t) {
            Port.log("HomeUnlock find HwPackageManagerServiceExImpl failed", t);
        }

        try {
            Class<?> hdm = XposedHelpers.findClass(HDM, cl);
            try {
                XposedHelpers.findAndHookMethod(hdm, "isDisableChangeRole",
                        Context.class, String.class, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (!on()) return;
                                if ("android.app.role.HOME".equals(param.args[1])) {
                                    param.setResult(Boolean.FALSE);
                                }
                            }
                        });
            } catch (Throwable t) {
                Port.log("HomeUnlock isDisableChangeRole hook failed", t);
            }
        } catch (Throwable t) {
            Port.log("HomeUnlock find HwDeviceManager failed", t);
        }

        try {
            Class<?> impl = XposedHelpers.findClass(HDM_IMPL, cl);
            try {
                XposedHelpers.findAndHookMethod(impl, "isChangeLauncherDisable",
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (!on()) return;
                                param.setResult(Boolean.FALSE);
                            }
                        });
            } catch (Throwable t) {
                Port.log("HomeUnlock isChangeLauncherDisable hook failed", t);
            }
        } catch (Throwable t) {
            Port.log("HomeUnlock find HwDeviceManagerImpl failed", t);
        }
        Port.log("HomeUnlockHooks installed");
    }

    private static void startFlagWatcher() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(2000L);
                } catch (InterruptedException e) {
                    return;
                }
                while (true) {
                    try {
                        sEnabled = Port.on(Port.KEY_HOME_UNLOCK);
                        Thread.sleep(1000L);
                    } catch (InterruptedException e) {
                        return;
                    } catch (Throwable t) {
                        try {
                            Thread.sleep(1000L);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
            }
        }, "HnHomeUnlockFlag");
        t.setDaemon(true);
        t.start();
    }

    private HomeUnlockHooks() {}
}
