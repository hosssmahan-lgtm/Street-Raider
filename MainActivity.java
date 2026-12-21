package com.webapp.bigfight.dmbw;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import android.util.Log;

import java.util.Arrays;
import java.util.List;

import ir.myket.billingclient.IabHelper;
import ir.myket.billingclient.util.IabResult;
import ir.myket.billingclient.util.Inventory;
import ir.myket.billingclient.util.Purchase;

public class MainActivity extends Activity {
    private static final String TAG = "StreetRaidersBilling";
    private static final List<String> SKUS = Arrays.asList(
        "coins_1000", "coins_3500", "coins_8000",
        "gems_100", "gems_350", "gems_800"
    );

    private WebView webView;
    private IabHelper helper;
    private volatile boolean billingReady = false;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(
            5894 | 1024 | 512 | 4096
        );

        webView = new WebView(this);
        webView.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowContentAccess(false);
        webView.addJavascriptInterface(new MyketBridge(), "Myket");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient());
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");

        helper = new IabHelper(this, BuildConfig.IAB_PUBLIC_KEY);
        helper.enableDebugLogging(BuildConfig.DEBUG, TAG);
        helper.startSetup(result -> {
            if (isFinishing() || helper == null) return;
            if (!result.isSuccess()) {
                Log.e(TAG, "Myket setup failed: " + result);
                runOnUiThread(() -> toast("اتصال به پرداخت مایکت برقرار نشد"));
                return;
            }
            billingReady = true;
            queryOwnedPurchases();
        });
    }

    private void queryOwnedPurchases() {
        if (helper == null || !billingReady) return;
        helper.queryInventoryAsync(true, SKUS, (result, inventory) -> {
            if (helper == null || result.isFailure() || inventory == null) {
                Log.e(TAG, "Inventory query failed: " + result);
                return;
            }
            for (String sku : SKUS) {
                Purchase purchase = inventory.getPurchase(sku);
                if (purchase != null) consumeAndDeliver(purchase);
            }
        });
    }

    private void consumeAndDeliver(Purchase purchase) {
        if (helper == null || purchase == null) return;
        helper.consumeAsync(purchase, (consumed, result) -> {
            if (result.isSuccess()) {
                String sku = consumed.getSku();
                String token = consumed.getToken();
                runOnUiThread(() -> {
                    if (webView != null) {
                        String js = "window.onMyketPurchase && window.onMyketPurchase("
                            + JSONObjectQuote(sku) + "," + JSONObjectQuote(token) + ")";
                        webView.evaluateJavascript(js, null);
                    }
                });
            } else {
                Log.e(TAG, "Consume failed: " + result);
                runOnUiThread(() -> toast("تأیید نهایی خرید ناموفق بود؛ دوباره بازی را باز کن"));
            }
        });
    }

    private static String JSONObjectQuote(String value) {
        if (value == null) return "null";
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private class MyketBridge {
        @JavascriptInterface public void ready() {
            Log.d(TAG, "Game bridge ready");
        }

        @JavascriptInterface public void buy(String sku) {
            runOnUiThread(() -> startPurchase(sku));
        }
    }

    private void startPurchase(String sku) {
        if (!SKUS.contains(sku)) {
            toast("شناسه خرید نامعتبر است");
            return;
        }
        if (!billingReady || helper == null) {
            toast("پرداخت مایکت هنوز آماده نیست");
            return;
        }
        helper.launchPurchaseFlow(this, sku, (IabResult result, Purchase purchase) -> {
            if (helper == null) return;
            if (result.isFailure() || purchase == null) {
                Log.e(TAG, "Purchase failed/cancelled: " + result);
                toast("خرید انجام نشد یا لغو شد");
                return;
            }
            if (!sku.equals(purchase.getSku())) {
                toast("اطلاعات خرید با محصول انتخاب‌شده مطابقت ندارد");
                return;
            }
            consumeAndDeliver(purchase);
        }, "street-raiders");
    }

    @Override protected void onDestroy() {
        if (helper != null) {
            helper.dispose();
            helper = null;
        }
        if (webView != null) {
            webView.removeJavascriptInterface("Myket");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
