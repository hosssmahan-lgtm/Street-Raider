package com.webapp.bigfight.dmbw;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ir.myket.billingclient.IabHelper;
import ir.myket.billingclient.util.IabResult;
import ir.myket.billingclient.util.Purchase;

public class MainActivity extends Activity {
    private static final String TAG = "StreetRaidersBilling";
    private static final String PAYLOAD = "street-raiders";
    private static final String PREFS = "street_raiders_billing";
    private static final String KEY_PENDING = "pending";     // consumed, not yet credited: "sku|token"
    private static final String KEY_DELIVERED = "delivered"; // tokens already credited
    private static final int MAX_CONSUME_RETRIES = 5;

    private static final List<String> SKUS = Arrays.asList(
        "coins_1000", "coins_3500", "coins_8000",
        "gems_100", "gems_350", "gems_800"
    );

    private WebView webView;
    private IabHelper helper;
    private SharedPreferences prefs;
    private volatile boolean billingReady = false;
    private boolean pageReady = false;
    private boolean consuming = false;
    private int consumeRetries = 0;
    private final ArrayDeque<Purchase> consumeQueue = new ArrayDeque<>();
    private final Set<String> inFlight = new HashSet<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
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
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                pageReady = true;
                flushPending();
            }
        });
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");

        helper = new IabHelper(this, BuildConfig.IAB_PUBLIC_KEY);
        helper.enableDebugLogging(false);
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

    // Purchases that are owned but not yet consumed (e.g. app closed mid-purchase).
    private void queryOwnedPurchases() {
        if (helper == null || !billingReady) return;
        try {
            helper.queryInventoryAsync(true, SKUS, (List<String>) null, (result, inventory) -> {
                if (helper == null || result.isFailure() || inventory == null) {
                    Log.e(TAG, "Inventory query failed: " + result);
                    return;
                }
                for (String sku : SKUS) {
                    Purchase purchase = inventory.getPurchase(sku);
                    if (purchase != null) enqueueConsume(purchase);
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Inventory query could not start", e);
        }
    }

    private boolean isAcceptable(Purchase purchase) {
        if (purchase == null) return false;
        String token = purchase.getToken();
        String sku = purchase.getSku();
        if (token == null || token.isEmpty() || sku == null || !SKUS.contains(sku)) return false;
        String pkg = purchase.getPackageName();
        return pkg == null || pkg.equals(getPackageName());
    }

    // SDK-verified purchase -> consume -> persist -> credit (only after consume succeeds).
    private void enqueueConsume(Purchase purchase) {
        if (!isAcceptable(purchase)) {
            Log.e(TAG, "Purchase rejected (invalid sku/token/package)");
            return;
        }
        consumeQueue.add(purchase);
        consumeNext();
    }

    private void consumeNext() {
        if (consuming || helper == null) return;
        final Purchase purchase = consumeQueue.poll();
        if (purchase == null) return;
        consuming = true;
        try {
            helper.consumeAsync(purchase, (consumed, result) -> {
                consuming = false;
                if (result.isSuccess()) {
                    consumeRetries = 0;
                    recordPending(purchase.getSku(), purchase.getToken());
                    flushPending();
                } else {
                    Log.e(TAG, "Consume failed: " + result);
                    toast("تأیید نهایی خرید ناموفق بود؛ دوباره بازی را باز کن");
                }
                consumeNext();
            });
        } catch (Exception e) {
            consuming = false;
            Log.e(TAG, "Consume could not start", e);
            if (consumeRetries++ < MAX_CONSUME_RETRIES && webView != null) {
                consumeQueue.addFirst(purchase);
                webView.postDelayed(this::consumeNext, 1000);
            }
        }
    }

    private Set<String> readSet(String key) {
        return new HashSet<>(prefs.getStringSet(key, new HashSet<String>()));
    }

    // A token that was already credited is never stored for credit again.
    private synchronized void recordPending(String sku, String token) {
        if (readSet(KEY_DELIVERED).contains(token)) return;
        Set<String> pending = readSet(KEY_PENDING);
        pending.add(sku + "|" + token);
        prefs.edit().putStringSet(KEY_PENDING, pending).commit();
    }

    private synchronized void markDelivered(String entry, String token) {
        Set<String> delivered = readSet(KEY_DELIVERED);
        Set<String> pending = readSet(KEY_PENDING);
        delivered.add(token);
        pending.remove(entry);
        prefs.edit()
            .putStringSet(KEY_DELIVERED, delivered)
            .putStringSet(KEY_PENDING, pending)
            .commit();
    }

    // Hands consumed purchases to the game once its page can receive them.
    private void flushPending() {
        runOnUiThread(() -> {
            if (webView == null || !pageReady) return;
            for (String entry : readSet(KEY_PENDING)) {
                int i = entry.indexOf('|');
                if (i <= 0) continue;
                final String sku = entry.substring(0, i);
                final String token = entry.substring(i + 1);
                if (readSet(KEY_DELIVERED).contains(token)) {
                    markDelivered(entry, token);
                    continue;
                }
                if (!inFlight.add(token)) continue;
                String js = "(function(){try{if(typeof window.onMyketPurchase==='function'){"
                    + "window.onMyketPurchase(" + JSONObject.quote(sku) + "," + JSONObject.quote(token) + ");"
                    + "return 'ok';}}catch(e){}return 'no';})()";
                webView.evaluateJavascript(js, value -> {
                    inFlight.remove(token);
                    if ("\"ok\"".equals(value)) markDelivered(entry, token);
                });
            }
        });
    }

    private void toast(String message) {
        runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_LONG).show());
    }

    private class MyketBridge {
        @JavascriptInterface public void ready() {
            Log.d(TAG, "Game bridge ready");
            pageReady = true;
            flushPending();
        }

        @JavascriptInterface public void buy(String sku) {
            runOnUiThread(() -> startPurchase(sku));
        }
    }

    private void startPurchase(String sku) {
        if (sku == null || !SKUS.contains(sku)) {
            toast("شناسه خرید نامعتبر است");
            return;
        }
        if (!billingReady || helper == null) {
            toast("پرداخت مایکت هنوز آماده نیست");
            return;
        }
        try {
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
                enqueueConsume(purchase);
            }, PAYLOAD);
        } catch (Exception e) {
            Log.e(TAG, "Purchase could not start", e);
            toast("عملیات قبلی هنوز در حال انجام است؛ چند لحظه بعد دوباره تلاش کن");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (helper == null || !helper.handleActivityResult(requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    @Override protected void onDestroy() {
        if (helper != null) {
            try {
                helper.dispose();
            } catch (Exception e) {
                Log.e(TAG, "dispose failed", e);
            }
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
