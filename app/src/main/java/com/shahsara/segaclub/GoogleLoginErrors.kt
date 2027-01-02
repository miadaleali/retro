package com.shahsara.segaclub

internal fun googleDeviceError(status: Int): String {
    val message = when (status) {
        7 -> "اتصال به گوگل برقرار نشد"
        10 -> "تنظیمات ورود گوگل برنامه را به پشتیبانی گزارش دهید"
        12501, 16 -> "ورود گوگل لغو شد"
        12502 -> "ورود گوگل در حال انجام است"
        else -> "ورود به حساب گوگل انجام نشد"
    }
    return "$message (G-$status)"
}

internal fun googleServerError(status: Int): String {
    val message = when (status) {
        401 -> "سرور نتوانست هویت گوگل را تأیید کند"
        403, 409 -> "اتصال این حساب به گوگل نیاز به بررسی پشتیبانی دارد"
        429 -> "کمی بعد دوباره تلاش کنید"
        else -> "سرویس ورود گوگل موقتاً در دسترس نیست"
    }
    return "$message (S-$status)"
}
