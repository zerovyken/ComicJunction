# ComicJunction ProGuard / R8 Rules
-keep class com.comicjunction.app.data.ManhwaEntity { *; }
-keep class * extends androidx.room.RoomDatabase
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
