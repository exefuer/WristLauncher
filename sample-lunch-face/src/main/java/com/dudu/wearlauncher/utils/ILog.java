package com.dudu.wearlauncher.utils;

import android.util.Log;

import java.io.File;
import java.io.FileWriter;

/**
 * Lunch 表盘插件里的日志工具（原版依赖 com.blankj:utilcodex）。
 *
 * 这里保留同样的公开方法签名、去掉第三方依赖：插件编译时绑定的是这些方法名，
 * 运行期由本类接管即可。
 */
public class ILog {

    private static String tag() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        if (stack.length > 3) {
            String name = stack[3].getClassName();
            int dot = name.lastIndexOf('.');
            return dot >= 0 ? name.substring(dot + 1) : name;
        }
        return "LunchFace";
    }

    public static void v(String msg) {
        Log.v(tag(), String.valueOf(msg));
    }

    public static void d(String msg) {
        Log.d(tag(), String.valueOf(msg));
    }

    public static void i(String msg) {
        Log.i(tag(), String.valueOf(msg));
    }

    public static void w(String msg) {
        Log.w(tag(), String.valueOf(msg));
    }

    public static void e(String msg) {
        Log.e(tag(), String.valueOf(msg));
    }

    public static void writeThrowableToFile(Throwable throwable, File file) {
        if (throwable == null || file == null) return;
        try (FileWriter writer = new FileWriter(file, true)) {
            writer.write(Log.getStackTraceString(throwable));
            writer.write("\n");
        } catch (Exception ignored) {
        }
    }
}
