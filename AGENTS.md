# راهنمای توسعه Retro
- پیش از تغییر، فایل‌های مرتبط را بررسی کن. امکانات بازی، WebSocket، ارتباط صوتی، بازی دونفره و شبیه‌سازها را حفظ کن.
- روی VPS با یک هسته، ۱ گیگابایت RAM و ۲ گیگابایت Swap هیچ Build محلی انجام نده. نصب Android Studio، SDK و NDK ممنوع است. به سرویس‌های دیگر دست نزن.
- تغییرات محلی را حفظ کن، در شاخه مستقل کار کن و پیش از Push گزارش بده و تأیید بگیر مگر اجازه صریح داشته باشی.
- فقط در GitHub Actions تست و APK تولید کن. مسیر گردش کار `.github/workflows/android-build.yml` است. پس از Push اجرای خودکار را بررسی کن. برای اجرای دستی از `scripts/build.sh`، برای بررسی از `scripts/status.sh` و برای دریافت در releases از `scripts/download-apk.sh` استفاده کن. آرگومان اول نام شاخه است و پیش‌فرض شاخه جاری است.
- خطاها را تا موفقیت رفع کن و لینک اجرا و آرتیفکت را گزارش بده. فضای آزاد را پیش از دانلود بررسی کن. APK و لاگ را وارد Git نکن.
- اطلاعات امضا فقط در GitHub Actions Secrets نگهداری شود. کلید اصلی را حفظ کن. بدون آن فقط Debug بساز. ساخت Keystore جدید، انتشار عمومی و GitHub Release نیاز به اجازه صریح دارند.

## ساختار پروژه
- ماژول :app با شناسه com.shahsara.segaclub در app/build.gradle.kts تعریف شده است. نسخه برنامه را با versionCode و versionName مدیریت کن. نسخه ابزارها در gradle/libs.versions.toml و gradle/wrapper/gradle-wrapper.properties است.
- در app/src/main/java/com/shahsara/segaclub رابط Compose از MainActivity.kt آغاز می‌شود. SegaAppController.kt وضعیت برنامه، ClubConnection.kt اتصال، VoiceChatEngine.kt کانال صوتی و NativeSegaSession.kt و NativeSegaLink.kt اجرای کنسول و هماهنگی بازی را مدیریت می‌کنند.
- server/src/index.js نقطه ورود Node.js است. server/src/socket/wsHub.js ارتباط اتاق‌ها و server/src/games منطق بازی‌ها را در بر دارند. فایل‌های games در دارایی‌های اندروید نیز بسته‌بندی می‌شوند. برای تست با سرور عملیاتی یا پایگاه داده کاری نکن.
- کتابخانه‌های آماده ARM64 در app/src/lockstep/jniLibs و رابط JNI در app/src/main/cpp/sega_native.c است. نیازی به بازسازی آن‌ها برای APK معمولی نیست.
- روی main و ci/android-build با Push تست‌های Node، تست واحد، ساخت Debug و تست رابط روی شبیه‌ساز اجرا می‌شوند. اجرای دستی مستلزم قرار گرفتن گردش کار در شاخه پیش‌فرض است. خروجی retro-debug با نسخه، شناسه اجرا و شماره تلاش ۱۴ روز نگهداری می‌شود. موفقیت کل اجرا را بررسی کن.
- ساخت APK و تست رابط در دو گردش کار مستقل هستند. نتیجه android-ui.yml را جداگانه بررسی و خطاها را گزارش کن. APK فقط از android-build.yml دریافت شود.
- برای هر تغییر نرم‌افزاری versionCode را افزایش بده و versionName را متناسب با تغییر اصلاح کن. برای تغییر صرفاً CI نسخه را ثابت نگه دار.
- فعلاً فقط Debug با امضای ثابت مجاز است. RETRO_DEBUG_SIGNING شامل رمز و کلید PKCS12 در یک Secret است. scripts/setup-debug-key.sh فقط برای راه‌اندازی اولیه پس از بررسی نبود کلید قبلی است. آن را در Build اجرا نکن. کلید را تغییر نده. signing.properties فقط روی اجراگر موقت ساخته می‌شود. app/google-services.json را وارد Git نکن.
