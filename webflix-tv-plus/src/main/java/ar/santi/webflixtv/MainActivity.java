package ar.santi.webflixtv;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public class MainActivity extends Activity {
    private static final String HOME = "https://www.netflix.com/";
    private static final String UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/%s Safari/537.36";

    private FrameLayout root;
    private WebView web;
    private WebChromeClient chrome;
    private PointerView pointer;
    private View loading, fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenCallback;
    private boolean keyboardVisible, pointerMode, menuDown;
    private String tvScript;
    private long downTime;
    private final Runnable hidePointer = () -> pointer.setVisibility(View.INVISIBLE);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        root = new FrameLayout(this);
        web = new WebView(this);
        pointer = new PointerView(this);
        pointer.setVisibility(View.INVISIBLE);
        loading = buildLoading();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
        int mx = getResources().getDisplayMetrics().widthPixels / 40;   // margen para overscan
        int my = getResources().getDisplayMetrics().heightPixels / 40;
        lp.setMargins(mx, my, mx, my);
        root.addView(web, lp);
        tvScript = readAsset("tv.js");
        root.addView(loading);
        root.addView(pointer);
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        String version = "130.0.0.0";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Chrome/([\\d.]+)")
                .matcher(s.getUserAgentString());
        if (m.find()) version = m.group(1);
        s.setUserAgentString(String.format(UA, version));
        CookieManager.getInstance().setAcceptCookie(true);

        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                loading.setVisibility(View.GONE);
                v.evaluateJavascript(tvScript, null);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return r.isForMainFrame() && !isNetflix(r.getUrl());
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) Toast.makeText(MainActivity.this,
                        "No se pudo cargar: " + e.getDescription(), Toast.LENGTH_LONG).show();
            }
        });

        web.setWebChromeClient(chrome = new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest req) {
                for (String res : req.getResources()) {
                    if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res)
                            && isNetflix(req.getOrigin())) {
                        req.grant(new String[]{res});
                        return;
                    }
                }
                req.deny();
            }
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                fullscreen = view;
                fullscreenCallback = cb;
                view.setBackgroundColor(Color.BLACK);
                root.addView(view, root.indexOfChild(pointer));
            }
            @Override public void onHideCustomView() {
                if (fullscreen == null) return;
                root.removeView(fullscreen);
                fullscreen = null;
                fullscreenCallback.onCustomViewHidden();
            }
        });

        // Con el teclado abierto se oculta el puntero.
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            boolean visible = insets.isVisible(WindowInsetsCompat.Type.ime());
            if (visible != keyboardVisible) {
                keyboardVisible = visible;
                if (visible) pointer.setVisibility(View.INVISIBLE);
                else showPointer(); // solo en modo puntero
            }
            return ViewCompat.onApplyWindowInsets(v, insets);
        });

        web.requestFocus();
        web.loadUrl(HOME);
    }

    private static boolean isNetflix(Uri u) {
        String h = u.getHost();
        return "https".equals(u.getScheme()) && h != null
                && (h.equals("netflix.com") || h.endsWith(".netflix.com"));
    }

    private View buildLoading() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Color.BLACK);
        box.addView(new ProgressBar(this));
        TextView t = new TextView(this);
        t.setText("Cargando Netflix…");
        t.setTextColor(Color.WHITE);
        t.setTextSize(20);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 32, 0, 0);
        box.addView(t);
        return box;
    }

    private void showPointer() {
        if (!pointerMode || keyboardVisible || loading.getVisibility() == View.VISIBLE) return;
        pointer.setVisibility(View.VISIBLE);
        pointer.removeCallbacks(hidePointer);
        pointer.postDelayed(hidePointer, 5000);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int key = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;

        // Menú (o mantener OK) alterna entre foco y puntero.
        if (key == KeyEvent.KEYCODE_MENU) {
            if (down && e.getRepeatCount() == 0) togglePointer();
            return true;
        }
        if (keyboardVisible) return super.dispatchKeyEvent(e);

        boolean watching = web.getUrl() != null && web.getUrl().contains("/watch/");

        // Botones multimedia: se traducen a los atajos del reproductor web.
        int media = 0;
        if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || key == KeyEvent.KEYCODE_MEDIA_PLAY
                || key == KeyEvent.KEYCODE_MEDIA_PAUSE) media = KeyEvent.KEYCODE_SPACE;
        else if (key == KeyEvent.KEYCODE_MEDIA_REWIND) media = KeyEvent.KEYCODE_DPAD_LEFT;
        else if (key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) media = KeyEvent.KEYCODE_DPAD_RIGHT;
        if (media != 0) return watching ? send(e, media) : true;

        boolean dpad = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean ok = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
        if (!dpad && !ok) return super.dispatchKeyEvent(e);
        if (loading.getVisibility() == View.VISIBLE) return true;

        if (ok) {
            if (down && e.getRepeatCount() == 0) menuDown = false;
            if (down && e.getRepeatCount() == 10) { menuDown = true; togglePointer(); }
            if (!down && !menuDown) {
                if (pointerMode) { showPointer(); click(); }
                else if (watching) { send(new KeyEvent(KeyEvent.ACTION_DOWN, key), KeyEvent.KEYCODE_SPACE);
                                     send(e, KeyEvent.KEYCODE_SPACE); }
                else clickFocused();
            }
            return true;
        }

        if (pointerMode) {
            showPointer();
            if (down) move(key, e.getRepeatCount());
        } else if (watching && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            return send(e, key);
        } else if (down) {
            String dir = key == KeyEvent.KEYCODE_DPAD_LEFT ? "left"
                    : key == KeyEvent.KEYCODE_DPAD_RIGHT ? "right"
                    : key == KeyEvent.KEYCODE_DPAD_UP ? "up" : "down";
            web.evaluateJavascript("window.__wf&&__wf.move('" + dir + "')", null);
        }
        return true;
    }

    private boolean send(KeyEvent e, int code) {
        web.requestFocus();
        return super.dispatchKeyEvent(new KeyEvent(e.getAction(), code));
    }

    private void togglePointer() {
        pointerMode = !pointerMode;
        pointer.removeCallbacks(hidePointer);
        if (pointerMode) showPointer(); else pointer.setVisibility(View.INVISIBLE);
        Toast.makeText(this, pointerMode ? "Modo puntero" : "Modo TV", Toast.LENGTH_SHORT).show();
    }

    private void click() {
        touch(KeyEvent.ACTION_DOWN);
        touch(KeyEvent.ACTION_UP);
    }

    /** Toca el centro del elemento enfocado (así los campos abren el teclado). */
    private void clickFocused() {
        web.evaluateJavascript("window.__wf?__wf.point():null", json -> {
            try {
                org.json.JSONObject o = new org.json.JSONObject(json);
                pointer.x = web.getLeft() + (float) o.getDouble("x") * web.getWidth();
                pointer.y = web.getTop() + (float) o.getDouble("y") * web.getHeight();
                click();
            } catch (org.json.JSONException ignored) { }
        });
    }

    private String readAsset(String name) {
        try (java.io.InputStream in = getAssets().open(name)) {
            java.util.Scanner sc = new java.util.Scanner(in, "UTF-8").useDelimiter("\\A");
            return sc.next();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void move(int key, int repeat) {
        float d = getResources().getDisplayMetrics().density;
        float step = Math.min(10 + repeat * 3, 50) * d; // acelera al mantener
        float nx = pointer.x, ny = pointer.y;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) nx -= step;
        else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) nx += step;
        else if (key == KeyEvent.KEYCODE_DPAD_UP) ny -= step;
        else ny += step;

        // Al llegar a un borde, desplaza la página o el carrusel.
        if (ny < 0 || ny >= pointer.getHeight()) scroll(0, ny < 0 ? 1 : -1);
        if (nx < 0 || nx >= pointer.getWidth()) scroll(nx < 0 ? -1 : 1, 0);

        pointer.x = Math.max(0, Math.min(nx, pointer.getWidth() - 1));
        pointer.y = Math.max(0, Math.min(ny, pointer.getHeight() - 1));
        pointer.invalidate();
        hover();
    }

    private View target() { return fullscreen != null ? fullscreen : web; }

    private void touch(int action) {
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return;
        long now = SystemClock.uptimeMillis();
        if (action == KeyEvent.ACTION_DOWN) downTime = now;
        MotionEvent ev = MotionEvent.obtain(downTime, now,
                action == KeyEvent.ACTION_DOWN ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP,
                pointer.x, pointer.y, 0);
        ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        ev.offsetLocation(-target().getLeft(), -target().getTop());
        target().dispatchTouchEvent(ev);
        ev.recycle();
    }

    private void hover() { mouse(MotionEvent.ACTION_HOVER_MOVE, 0, 0); }

    private void scroll(float h, float v) { mouse(MotionEvent.ACTION_SCROLL, h, v); }

    private void mouse(int action, float h, float v) {
        MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
        p.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
        c.x = pointer.x - target().getLeft();
        c.y = pointer.y - target().getTop();
        c.setAxisValue(MotionEvent.AXIS_HSCROLL, h);
        c.setAxisValue(MotionEvent.AXIS_VSCROLL, v);
        long now = SystemClock.uptimeMillis();
        MotionEvent ev = MotionEvent.obtain(now, now, action, 1,
                new MotionEvent.PointerProperties[]{p}, new MotionEvent.PointerCoords[]{c},
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        target().dispatchGenericMotionEvent(ev);
        ev.recycle();
    }

    @Override public void onBackPressed() {
        if (fullscreen != null) { chrome.onHideCustomView(); return; }
        web.evaluateJavascript("window.__wf?__wf.back():false", closed -> {
            if ("true".equals(closed)) return;
            if (web.canGoBack()) web.goBack();
            else finish();
        });
    }

    @Override protected void onPause() {
        CookieManager.getInstance().flush();
        web.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override protected void onDestroy() {
        root.removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
