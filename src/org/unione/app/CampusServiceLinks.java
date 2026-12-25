package org.unione.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/** Opens verified provider-owned services without impersonating their authorization. */
final class CampusServiceLinks {
    static final String WELINK_PACKAGE = "com.huawei.welink";
    static final String WECHAT_PACKAGE = "com.tencent.mm";
    static final String ALIPAY_PACKAGE = "com.eg.android.AlipayGphone";

    static final String WELINK_DOWNLOAD = "https://www.huaweicloud.com/product/welink-download.html";
    static final String WECHAT_DOWNLOAD = "https://weixin.qq.com/";
    static final String ALIPAY_DOWNLOAD = "https://www.alipay.com/";
    static final String RECHARGE_GUIDE = "https://net.usst.edu.cn/2019/0702/c6847a160649/page.htm";
    static final String PAYMENT_GUIDE = "https://net.usst.edu.cn/2022/1026/c6850a281617/page.htm";
    static final String DORM_GUIDE = "https://zwc.usst.edu.cn/2024/0228/c15898a315603/page.htm";

    private CampusServiceLinks() {}

    /** A launch is not proof of provider sign-in or data authorization. */
    static boolean launchPackage(Activity activity, String packageName) {
        try {
            Intent intent = activity.getPackageManager().getLaunchIntentForPackage(packageName);
            if (intent == null) return false;
            activity.startActivity(intent);
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }



    static void openWechat(Activity activity) {
        launchOrOfferDownload(activity, WECHAT_PACKAGE, "微信", WECHAT_DOWNLOAD);
    }

    static void openAlipay(Activity activity) {
        launchOrOfferDownload(activity, ALIPAY_PACKAGE, "支付宝", ALIPAY_DOWNLOAD);
    }

    static void showRecharge(Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle("校园卡充值")
                .setItems(new String[]{"支付宝 · 校园生活 → 一卡通", "微信 · 校园宝 → 充饭卡", "学校充值操作说明"}, (dialog, which) -> {
                    if (which == 0) {
                        showRechargeInstructions(activity, "支付宝", "校园生活 → 一卡通 → 上海理工大学", true);
                    } else if (which == 1) {
                        showRechargeInstructions(activity, "微信", "搜索公众号「校园宝」→ 充饭卡 → 上海理工大学", false);
                    } else {
                        openPublicLink(activity, RECHARGE_GUIDE);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }


    private static void showRechargeInstructions(Activity activity, String name, String route, boolean alipay) {
        new AlertDialog.Builder(activity)
                .setTitle(name + "充值")
                .setMessage("打开后选择：" + route + "。\n核对学号、姓名、充值金额后，在官方支付页面自行确认付款。")
                .setPositiveButton("打开" + name, (dialog, which) -> {
                    if (alipay) openAlipay(activity); else openWechat(activity);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private static void launchOrOfferDownload(Activity activity, String packageName, String name, String website) {
        if (launchPackage(activity, packageName)) return;
        new AlertDialog.Builder(activity)
                .setTitle("暂时无法打开" + name)
                .setMessage("请确认已安装官方应用，也可以前往官网下载。\n\n" + website)
                .setPositiveButton("官方入口", (dialog, which) -> openPublicLink(activity, website))
                .setNeutralButton("复制链接", (dialog, which) -> copyPublicLink(activity, website))
                .setNegativeButton("取消", null)
                .show();
    }

    static void openPublicLink(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException unavailable) {
            new AlertDialog.Builder(activity)
                    .setTitle("官方链接")
                    .setMessage(url)
                    .setPositiveButton("复制链接", (dialog, which) -> copyPublicLink(activity, url))
                    .setNegativeButton("关闭", null)
                    .show();
        }
    }

    private static void copyPublicLink(Activity activity, String url) {
        ClipboardManager manager = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager == null) return;
        manager.setPrimaryClip(ClipData.newPlainText("官方链接", url));
        Toast.makeText(activity, "已复制官方链接", Toast.LENGTH_SHORT).show();
    }
}
