Street Raiders - Myket Android project

این پروژه فایل بازی HTML را در assets/index.html اجرا می‌کند و پل JavaScript به SDK پرداخت مایکت دارد.

Package ID: com.webapp.bigfight.dmbw
SDK dependency: ir.myket:billing:2.3
SKUها:
coins_1000, coins_3500, coins_8000, gems_100, gems_350, gems_800

ساخت APK با GitHub Actions:
1) کل محتویات این پوشه را در ریشه مخزن Street-Raider قرار بده (فایل‌های مخزن قبلی را در صورت نیاز نگه ندار؛ ساختار را جایگزین کن).
2) در GitHub > Actions، workflow با نام Build Street Raiders APK را اجرا کن.
3) پس از پایان موفق، از بخش Artifacts فایل Street-Raiders-debug را دانلود کن.

توجه مهم:
- این پروژه هنوز روی runner واقعی کامپایل و روی گوشی آزمایش نشده است.
- ZIP نمونه رسمی موجود در ورودی، نسخه 2.2 است؛ پروژه بر اساس راهنمای ارسالی کاربر روی 2.3 تنظیم شده. اگر Maven مایکت نسخه 2.3 را ارائه نکند یا امضای API تغییر کرده باشد، باید خطای build بررسی و اصلاح شود.
- نسخه debug برای تست است؛ برای انتشار نهایی باید release signing و کلید امضای پایدار تنظیم شود.
- تحویل سکه/جم پس از callback موفق مصرف خرید انجام می‌شود. برای بازی آنلاین یا ارزش مالی قابل توجه، اعتبارسنجی سمت سرور و ذخیره امن تراکنش‌ها هم لازم است.
