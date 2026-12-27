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
    private boolean keyboardVisible;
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
        root.addView(web);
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
                showPointer();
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
                else showPointer();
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
        if (keyboardVisible || loading.getVisibility() == View.VISIBLE) return;
        pointer.setVisibility(View.VISIBLE);
        pointer.removeCallbacks(hidePointer);
        pointer.postDelayed(hidePointer, 5000);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        // El teclado maneja sus teclas; no se mueve el puntero.
        if (keyboardVisible) return super.dispatchKeyEvent(e);
        int key = e.getKeyCode();
        boolean dpad = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean ok = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
        if (!dpad && !ok) return super.dispatchKeyEvent(e);
        if (loading.getVisibility() == View.VISIBLE) return true;

        showPointer();
        if (dpad && e.getAction() == KeyEvent.ACTION_DOWN) move(key, e.getRepeatCount());
        if (ok && e.getRepeatCount() == 0) touch(e.getAction());
        return true;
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
        target().dispatchTouchEvent(ev);
        ev.recycle();
    }

    private void hover() { mouse(MotionEvent.ACTION_HOVER_MOVE, 0, 0); }

    private void scroll(float h, float v) { mouse(MotionEvent.ACTION_SCROLL, h, v); }

    private void mouse(int action, float h, float v) {
        MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
        p.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
        c.x = pointer.x;
        c.y = pointer.y;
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
        if (fullscreen != null) chrome.onHideCustomView();
        else if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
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
