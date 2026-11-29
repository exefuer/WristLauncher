# ===== 腕启 R8 规则 =====

# 保留行号，崩溃栈可读
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod

# LuaJ：Watchmaker 表盘的 Lua 表达式运行时（大量反射/动态调用）
-keep class org.luaj.** { *; }
-dontwarn org.luaj.**

# 自定义 View：可能被 XML inflate 或插件反射创建
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# AIDL / 跨进程接口（第三方小组件协议）
-keep interface com.exefuer.widget.** { *; }
-keep class com.exefuer.widget.** { *; }

# 反射调用插件（Lunch 表盘）用到的回调名，保留在插件里；本应用侧仅保留 View 子类
-keep public class * extends android.view.View {
    public <init>(...);
}

# WebView / JS 桥（若有）
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# 枚举与序列化字段
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# 不因缺失的可选依赖而失败
-dontwarn org.slf4j.**
-dontwarn org.apache.**