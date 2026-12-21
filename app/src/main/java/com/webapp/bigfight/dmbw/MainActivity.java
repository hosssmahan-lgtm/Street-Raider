package com.webapp.bigfight.dmbw;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import ir.myket.billingclient.IabHelper;
import ir.myket.billingclient.util.Purchase;

public class MainActivity extends Activity {
    private static final String TAG = "StreetRaidersBilling";
    private static final String PENDING = "pending:";
    private static final String DONE = "done:";
    private static final List<String> SKUS = Arrays.asList(
        "coins_1000", "coins_3500", "coins_8000",
        "gems_100", "gems_350", "gems_800"
    );

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable retry = this::deliverPending;
    private WebView webView;
    private IabHelper helper;
    private SharedPreferences ledger;
    private boolean billingReady = false;
    private boolean busy = false;
    private boolean pageReady = false;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(5894 | 1024 | 512 | 4096);
        ledger = getSharedPreferences("purchases", MODE_PRIVATE);

        webView = new WebView(this);
        webView.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowContentAccess(false);
        webView.addJavascriptInterface(new MyketBridge(), "Myket");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                pageReady = true;
                deliverPending();
            }
        });
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");

        helper = new IabHelper(this, BuildConfig.IAB_PUBLIC_KEY);
        helper.enableDebugLogging(false, TAG);
        helper.startSetup(result -> {
            if (isFinishing() || helper == null) return;
            if (!result.isSuccess()) {
                Log.e(TAG, "Myket setup failed: " + result.getResponse());
                toast("اتصال به پرداخت مایکت برقرار نشد");
                return;
            }
            billingReady = true;
            queryOwnedPurchases();
        });
    }

    private void queryOwnedPurchases() {
        if (helper == null || !billingReady || busy) return;
        busy = true;
        try {
            helper.queryInventoryAsync(true, SKUS, (result, inventory) -> {
                busy = false;
                if (helper == null || result.isFailure() || inventory == null) return;
                List<Purchase> owned = new ArrayList<>();
                for (String sku : SKUS) {
                    Purchase purchase = inventory.getPurchase(sku);
                    if (purchase != null) owned.add(purchase);
                }
                consumeNext(owned);
            });
        } catch (Exception e) {
            busy = false;
            Log.e(TAG, "Inventory query failed", e);
        }
    }

    // Consumes one purchase at a time; credit is queued only after a successful consume.
    private void consumeNext(List<Purchase> queue) {
        if (helper == null || queue.isEmpty()) {
            busy = false;
            return;
        }
        busy = true;
        Purchase purchase = queue.remove(0);
        try {
            helper.consumeAsync(purchase, (consumed, result) -> {
                if (result.isSuccess()) {
                    String token = consumed.getToken();
                    if (!ledger.contains(DONE + token)) {
                        ledger.edit().putString(PENDING + token, consumed.getSku()).commit();
                    }
                    deliverPending();
                } else {
                    Log.e(TAG, "Consume failed: " + result.getResponse());
                    toast("تأیید نهایی خرید ناموفق بود؛ دوباره بازی را باز کن");
                }
                consumeNext(queue);
            });
        } catch (Exception e) {
            busy = false;
            Log.e(TAG, "Consume failed", e);
        }
    }

    // A purchase stays pending until the game page has a handler to receive it.
    private void deliverPending() {
        handler.removeCallbacks(retry);
        if (webView == null || !pageReady) return;
        for (Map.Entry<String, ?> entry : ledger.getAll().entrySet()) {
            if (!entry.getKey().startsWith(PENDING)) continue;
            String token = entry.getKey().substring(PENDING.length());
            String sku = String.valueOf(entry.getValue());
            String js = "(function(){if(typeof window.onMyketPurchase!=='function')return false;"
                + "window.onMyketPurchase(" + JSONObject.quote(sku) + "," + JSONObject.quote(token) + ");"
                + "return true;})()";
            webView.evaluateJavascript(js, value -> {
                if ("false".equals(value)) {
                    handler.removeCallbacks(retry);
                    handler.postDelayed(retry, 2000);
                } else {
                    ledger.edit().remove(PENDING + token).putBoolean(DONE + token, true).commit();
                }
            });
            return; // one delivery per pass
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private class MyketBridge {
        @JavascriptInterface public void ready() {
            runOnUiThread(() -> deliverPending());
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
        if (!billingReady || helper == null || busy) {
            toast("پرداخت مایکت هنوز آماده نیست");
            return;
        }
        busy = true;
        try {
            helper.launchPurchaseFlow(this, sku, (result, purchase) -> {
                busy = false;
                if (helper == null) return;
                if (result.isFailure() || purchase == null) {
                    toast("خرید انجام نشد یا لغو شد");
                    queryOwnedPurchases();
                    return;
                }
                if (!sku.equals(purchase.getSku())) {
                    toast("اطلاعات خرید با محصول انتخاب‌شده مطابقت ندارد");
                    return;
                }
                List<Purchase> one = new ArrayList<>();
                one.add(purchase);
                consumeNext(one);
            }, "street-raiders");
        } catch (Exception e) {
            busy = false;
            Log.e(TAG, "Purchase could not start", e);
            toast("شروع خرید ممکن نشد");
        }
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(retry);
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
