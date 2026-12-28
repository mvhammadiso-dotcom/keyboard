package uz.mros.keyboard;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Ikki oyna:
 *  - yangilangandan keyin birinchi kirishda bir marta chiqadigan "Android 17 uchun yangilanish";
 *  - "Kamchilik yozish": matn GitHub Issue bo'lib ochiladi, .github/workflows/kamchilik.yml uni xatolar.txt ga yozadi.
 * GitHub kaliti ilovada saqlanmaydi: xabarni foydalanuvchi o'z akkaunti bilan yuboradi.
 */
public final class AppNotice {
    private static final String REPO = "mvhammadiso-dotcom/keyboard";
    private static final String APP = "MROS Keyboard";
    private static final int MAX = 1200;
    /** true: Android 17 dan past telefonlarda versiya OLD bo'lib ko'rinadi. */
    private static final boolean SPLIT = true;
    private static final String OLD = "16.9.9";

    /** "uz", "ru" yoki "en" */
    public static String lang = "uz";

    private AppNotice() { }

    private static boolean on17() { return Build.VERSION.SDK_INT >= 37; }

    /**
     * Foydalanuvchiga ko'rinadigan versiya: Android 17 da haqiqiysi (17.0.0), undan pastida "16.9.9 (yig'ilish)".
     * Telefon Android 17 ga o'tishi bilan o'zi 17.x ga almashadi. Yangilanishni solishtirishda ishlatilmaydi.
     */
    public static String shown(String name, long build) {
        return !SPLIT || on17() ? name : OLD + " (" + build + ")";
    }

    /** Shu versiya va Android 17 holati uchun belgi. */
    static String key(Context c) {
        PackageInfo pi = info(c);
        return pi == null ? "" : pi.versionName + (on17() ? "+17" : "");
    }

    /** Xabar ko'rilganmi yoki ilova yangi o'rnatilganmi (klaviatura ichidagi xabar uchun). */
    static boolean done(Context c) {
        try {
            PackageInfo pi = info(c);
            String seen = c.getSharedPreferences("app_notice", Context.MODE_PRIVATE).getString("seen", null);
            return pi == null || key(c).equals(seen) || (seen == null && pi.firstInstallTime == pi.lastUpdateTime);
        } catch (RuntimeException e) {
            return true; // telefon hali qulfdan ochilmagan
        }
    }

    static void markSeen(Context c) {
        try {
            c.getSharedPreferences("app_notice", Context.MODE_PRIVATE).edit().putString("seen", key(c)).apply();
        } catch (RuntimeException ignored) { }
    }

    private static String mine(PackageInfo pi) {
        long code = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        return shown(pi.versionName, code % 10_000);
    }

    /** Yangilangandan keyin bir marta. Yangi o'rnatilganda chiqmaydi. Oyna chiqsa true; yopilganda onClose chaqiriladi. */
    public static boolean updated(Activity a, Runnable onClose) {
        SharedPreferences sp = prefs(a);
        PackageInfo pi = info(a);
        if (pi == null || pi.versionName == null) return false;
        // Android 17 ga o'tilganda ham bir marta chiqadi
        String now = key(a);
        String seen = sp.getString("seen", null);
        if (now.equals(seen)) return false;
        sp.edit().putString("seen", now).apply();
        if (seen == null && pi.firstInstallTime == pi.lastUpdateTime) return false;

        Card c = new Card(a);
        c.title(t("Android 17 uchun yangilanish", "Обновление для Android 17", "Update for Android 17"));
        c.text(APP + " " + mine(pi), true);
        c.text(t("Ilova so‘nggi Android 17 uchun yangilandi.", "Приложение обновлено для новейшей Android 17.",
                "The app has been updated for the latest Android 17.")
                + "\n" + t("Telefoningizda: Android ", "На вашем телефоне: Android ", "Your phone runs Android ") + Build.VERSION.RELEASE + "."
                + (SPLIT && !on17() ? " " + t("Telefon Android 17 ga o‘tganda ilova versiyasi ham 17 bo‘ladi.",
                "Когда телефон обновится до Android 17, версия приложения тоже станет 17.",
                "When the phone moves to Android 17, the app version becomes 17 too.") : ""), false);
        c.text(t("Kamchilik topsangiz, sozlamalardagi “Kamchilik yozish” orqali yuboring.",
                "Нашли ошибку? Отправьте её через «Сообщить об ошибке» в настройках.",
                "Found a problem? Send it with “Report a problem” in settings."), false);
        c.button(t("Davom etish", "Продолжить", "Continue"), true, c.dialog::dismiss);
        c.button(t("Kamchilik yozish", "Сообщить об ошибке", "Report a problem"), false, () -> {
            c.dialog.dismiss();
            report(a);
        });
        if (onClose != null) c.dialog.setOnDismissListener(d -> onClose.run());
        return c.show();
    }

    /** Kamchilik yozish oynasi. */
    public static void report(Activity a) {
        SharedPreferences sp = prefs(a);
        Card c = new Card(a);
        c.title(t("Kamchilik yozish", "Сообщить об ошибке", "Report a problem"));
        c.text(t("Nima ishlamayapti? Qaysi oynada va nimani bosganda bo‘lganini yozing.",
                "Что не работает? Напишите, на каком экране и после какого нажатия.",
                "What went wrong? Say which screen you were on and what you tapped."), false);
        EditText e = c.input(sp.getString("draft", ""));
        c.text(t("GitHub ochiladi, u yerda yuborishni tasdiqlaysiz (GitHub akkaunti kerak). Ilova versiyasi, Android versiyasi va telefon modeli qo‘shiladi. ",
                "Откроется GitHub, там подтвердите отправку (нужен аккаунт GitHub). Добавятся версия приложения, Android и модель телефона. ",
                "GitHub opens so you can confirm (a GitHub account is needed). App version, Android version and phone model are added. ")
                + t("Yuborilgan matn hammaga ko‘rinadi, shaxsiy ma’lumot yozmang.", "Текст будет виден всем, не пишите личные данные.", "The text is public, do not include personal details."), false);
        c.button(t("Yuborish", "Отправить", "Send"), true, () -> {
            String s = e.getText().toString().trim();
            if (s.length() < 5) {
                Toast.makeText(a, t("Kamchilikni yozing", "Опишите ошибку", "Describe the problem"), Toast.LENGTH_SHORT).show();
                return;
            }
            if (send(a, s)) {
                sp.edit().remove("draft").apply();
                c.dialog.dismiss();
            } else {
                Toast.makeText(a, t("Brauzer topilmadi", "Браузер не найден", "No browser found"), Toast.LENGTH_SHORT).show();
            }
        });
        c.button(t("Bekor qilish", "Отмена", "Cancel"), false, c.dialog::dismiss);
        // Yopilib qolsa ham yozilgan matn yo'qolmaydi
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int n, int after) { }
            @Override public void onTextChanged(CharSequence s, int st, int before, int n) { }
            @Override public void afterTextChanged(Editable s) { sp.edit().putString("draft", s.toString()).apply(); }
        });
        c.show();
    }

    private static boolean send(Activity a, String text) {
        PackageInfo pi = info(a);
        String first = text.replaceAll("\\s+", " ");
        if (first.length() > 60) first = first.substring(0, 60).trim() + "…";
        String body = text + "\n\n---\nVersiya: " + (pi == null ? "?" : pi.versionName + (SPLIT && !on17() ? ", ko'rinishi " + mine(pi) : ""))
                + "\nAndroid: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"
                + "\nTelefon: " + Build.MANUFACTURER + " " + Build.MODEL;
        Uri u = Uri.parse("https://github.com/" + REPO + "/issues/new").buildUpon()
                .appendQueryParameter("title", "[Kamchilik] " + first)
                .appendQueryParameter("body", body).build();
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, u));
            return true;
        } catch (Exception x) {
            return false;
        }
    }

    private static String t(String uz, String ru, String en) {
        return "ru".equals(lang) ? ru : "en".equals(lang) ? en : uz;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("app_notice", Context.MODE_PRIVATE);
    }

    private static PackageInfo info(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (Exception e) {
            return null;
        }
    }

    /** iPhone uslubidagi yumaloq kartochka: tizim mavzusiga qarab oq yoki qora. */
    private static final class Card {
        final Activity a;
        final Dialog dialog;
        final LinearLayout body;
        final boolean dark;
        final int ink, soft, fill, blue;

        Card(Activity a) {
            this.a = a;
            dark = (a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            ink = dark ? Color.WHITE : 0xFF111114;
            soft = dark ? 0xFFA9A9B2 : 0xFF63636B;
            fill = dark ? 0xFF2E2E33 : 0xFFEFEFF4;
            blue = dark ? 0xFF0A84FF : 0xFF0071E3;
            dialog = new Dialog(a);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(22), dp(24), dp(22), dp(18));
        }

        int dp(float v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }

        GradientDrawable round(int color, float r) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(color);
            g.setCornerRadius(dp(r));
            return g;
        }

        TextView label(String s, float size, int color, boolean bold) {
            TextView v = new TextView(a);
            v.setText(s);
            v.setTextSize(size);
            v.setTextColor(color);
            if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            return v;
        }

        void add(View v, float top) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = dp(top);
            body.addView(v, p);
        }

        void title(String s) { add(label(s, 22, ink, true), 0); }

        void text(String s, boolean strong) {
            TextView v = label(s, 15, strong ? ink : soft, false);
            v.setLineSpacing(0, 1.12f);
            add(v, strong ? 4 : 12);
        }

        EditText input(String value) {
            EditText e = new EditText(a);
            e.setText(value);
            e.setSelection(e.length());
            e.setTextSize(16);
            e.setTextColor(ink);
            e.setGravity(Gravity.TOP | Gravity.START);
            e.setMinLines(4);
            e.setMaxLines(8);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX)});
            e.setBackground(round(fill, 16));
            e.setPadding(dp(14), dp(12), dp(14), dp(12));
            e.setContentDescription(t("Kamchilik matni", "Текст ошибки", "Problem description"));
            add(e, 14);
            return e;
        }

        void button(String s, boolean main, Runnable r) {
            TextView v = label(s, 17, main ? Color.WHITE : (dark ? 0xFF4DA3FF : blue), main);
            v.setGravity(Gravity.CENTER);
            v.setMinHeight(dp(50));
            v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), round(main ? blue : fill, 25), round(Color.WHITE, 25)));
            v.setClickable(true);
            v.setFocusable(true);
            v.setOnClickListener(x -> r.run());
            add(v, main ? 20 : 10);
        }

        boolean show() {
            ScrollView sv = new ScrollView(a);
            sv.setBackground(round(dark ? 0xFF1C1C1F : Color.WHITE, 30));
            sv.addView(body);
            dialog.setContentView(sv);
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                int screen = a.getResources().getDisplayMetrics().widthPixels;
                w.setLayout(Math.min(screen - dp(36), dp(420)), ViewGroup.LayoutParams.WRAP_CONTENT);
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            if (a.isFinishing() || a.isDestroyed()) return false;
            try {
                dialog.show();
                return true;
            } catch (RuntimeException e) {
                return false;
            }
        }
    }
}
