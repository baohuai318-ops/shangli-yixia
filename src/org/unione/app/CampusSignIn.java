package org.unione.app;

import android.app.Activity;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import android.widget.*;
import org.json.JSONObject;

final class CampusSignIn {
    private static boolean profileReady;
    private final Activity activity;
    private final ScrollView layout;
    private final EditText account;
    private final EditText password;
    private final Button submit;
    private boolean submitted;

    static void prepareProfile() {
        if (!profileReady) {
            WebView.setDataDirectorySuffix("school");
            profileReady = true;
        }
    }

    static boolean officialForm(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        return "https".equals(uri.getScheme()) && "ids6.usst.edu.cn".equals(uri.getHost())
                && uri.getUserInfo() == null && "/authserver/login".equals(uri.getPath());
    }

    CampusSignIn(Activity activity, LinearLayout root, Runnable onSubmit) {
        this.activity = activity;
        layout = new ScrollView(activity);
        layout.setFillViewport(true);
        layout.setVisibility(View.GONE);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(40), dp(24), dp(24));
        layout.addView(form);
        root.addView(layout, new LinearLayout.LayoutParams(-1, 0, 1));

        ImageView logo = new ImageView(activity);
        logo.setImageDrawable(activity.getApplicationInfo().loadIcon(activity.getPackageManager()));
        form.addView(logo, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView brand = title("上理一下", 36, activity.getColor(R.color.ink));
        brand.setPadding(0, dp(12), 0, 0);
        form.addView(brand);
        TextView heading = title("使用校园统一身份认证登录", 16, activity.getColor(R.color.muted));
        heading.setPadding(0, dp(8), 0, dp(24));
        heading.setAccessibilityHeading(true);
        form.addView(heading);
        account = field(form, "学号", InputType.TYPE_CLASS_NUMBER);
        password = field(form, "统一身份认证密码",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        account.setAutofillHints(View.AUTOFILL_HINT_USERNAME);
        password.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        account.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        password.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        password.setOnEditorActionListener((field, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE || !submitEnabled()) return false;
            onSubmit.run();
            return true;
        });
        submit = new Button(activity);
        submit.setText("登录");
        submit.setTextSize(16);
        submit.setTextColor(activity.getColor(R.color.on_primary));
        submit.setAllCaps(false);
        submit.setMinimumHeight(dp(52));
        submit.setStateListAnimator(null);
        GradientDrawable background = new GradientDrawable();
        background.setColor(activity.getColor(R.color.accent));
        background.setCornerRadius(activity.getResources().getDimension(R.dimen.button_radius));
        submit.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33ffffff), background, null));
        submit.setOnClickListener(v -> onSubmit.run());
        form.addView(submit, new LinearLayout.LayoutParams(-1, -2));
        TextView note = title("由上海理工大学验证，上理一下 不保存密码", 13, activity.getColor(R.color.muted));
        note.setPadding(0, dp(16), 0, 0);
        form.addView(note);
        TextView privacy=title("隐私政策",14,activity.getColor(R.color.accent));privacy.setPadding(0,dp(8),0,dp(8));privacy.setOnClickListener(v->PrivacyPolicy.show(activity));privacy.setFocusable(true);form.addView(privacy);
    }

    private boolean submitEnabled() {
        return submit.isEnabled();
    }

    private EditText field(LinearLayout parent, String name, int type) {
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setTextSize(16);
        field.setInputType(type);
        field.setHint(name);
        field.setContentDescription(name);
        field.setSaveEnabled(false);
        field.setMinimumHeight(dp(54));
        field.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius(dp(12));
        box.setColor(activity.getColor(R.color.surface));
        box.setStroke(dp(1), activity.getColor(R.color.rule));
        field.setBackground(box);
        field.setTextColor(activity.getColor(R.color.ink));
        field.setHintTextColor(activity.getColor(R.color.muted));
        field.setOnFocusChangeListener((v, focused) ->
                box.setStroke(dp(focused ? 2 : 1), focused ? activity.getColor(R.color.accent) : activity.getColor(R.color.rule)));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.bottomMargin = dp(16);
        parent.addView(field, size);
        return field;
    }

    private TextView title(String value, int size, int color) {
        TextView text = new TextView(activity);
        text.setText(value);
        Chrome.type(text,size);
        text.setTextColor(color);
        text.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return text;
    }

    private int dp(int points) {
        return Math.round(points * activity.getResources().getDisplayMetrics().density);
    }

    void prepare(WebView web) {
        submitted = false;
        show(web);
        submit.setEnabled(false);
        submit.setAlpha(0.5f);
    }

    void show(WebView web) {
        submit.setAlpha(1f);
        submit.setEnabled(true);
        layout.setVisibility(View.VISIBLE);
        web.setVisibility(View.GONE);
        layout.requestFocus();
    }

    void arrive(WebView web, TextView status) {
        if (submitted) {
            hide(web);
            status.setText("请查看学校提示，完成认证。");
            return;
        }
        String url = web.getUrl();
        web.evaluateJavascript("""
            (() => {
              const form = document.getElementById('casLoginForm');
              const captcha = document.getElementById('captchaResponse');
              const visible = captcha && captcha.getClientRects().length &&
                  getComputedStyle(captcha).visibility !== 'hidden';
              return !!form && !visible;
            })()
            """, result -> {
            if (!url.equals(web.getUrl())) return;
            if ("true".equals(result)) {
                show(web);
                status.setText("上海理工大学");
            } else {
                hide(web);
                status.setText("请在学校认证页完成验证。");
            }
        });
    }

    void hide(WebView web) {
        layout.setVisibility(View.GONE);
        if (web != null) web.setVisibility(View.VISIBLE);
        password.setText("");
    }

    boolean visible() {
        return layout.getVisibility() == View.VISIBLE;
    }

    void submit(WebView web, TextView status) {
        if (!visible() || !submit.isEnabled() || !officialForm(web.getUrl())) return;
        String username = account.getText().toString().trim();
        if (username.isEmpty()) {
            account.setError("请输入学号");
            account.requestFocus();
            return;
        }
        if (password.length() == 0) {
            password.setError("请输入密码");
            password.requestFocus();
            return;
        }
        String secret = password.getText().toString();
        submitted = true;
        password.setText("");
        submit.setEnabled(false);
        ((InputMethodManager) activity.getSystemService(Activity.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(password.getWindowToken(), 0);
        status.setText("正在登录…");
        String script = """
            (() => {
              if (location.origin !== 'https://ids6.usst.edu.cn' || location.pathname !== '/authserver/login')
                return false;
              const form = document.getElementById('casLoginForm');
              const user = form?.querySelector('input[name=username]');
              const pass = form?.querySelector('input[name=password][type=password]');
              const button = form?.querySelector('button[type=submit],input[type=submit]');
              if (!form || !user || !pass || !button ||
                  new URL(form.action, location.href).origin !== location.origin) return false;
              user.value = %s;
              pass.value = %s;
              for (const field of [user, pass]) {
                field.dispatchEvent(new Event('input', {bubbles:true}));
                field.dispatchEvent(new Event('change', {bubbles:true}));
              }
              button.click();
              return true;
            })()
            """.formatted(JSONObject.quote(username), JSONObject.quote(secret));
        web.evaluateJavascript(script, result -> {
            if (!"true".equals(result)) {
                hide(web);
                status.setText("请在学校认证页完成验证。");
            }
        });
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed() && visible() && !submit.isEnabled()) {
                hide(web);
                status.setText("请在学校认证页查看登录结果或完成验证。");
            }
        }, 8000);
    }
}
