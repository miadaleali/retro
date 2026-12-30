# The bridge is called by name from the embedded emulator.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keepattributes RuntimeVisibleAnnotations,Signature,InnerClasses,EnclosingMethod
