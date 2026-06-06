# --- CONFIGURAÇÃO AGRESSIVA R8/PROGUARD (MATURIDADE V17) ---

# 1. Otimizações de Código
-optimizationpasses 5
-allowaccessmodification
-mergeinterfacesaggressively
-overloadaggressively

# 2. Obfuscação Profunda
-repackageclasses ''
-allowaccessmodification
-useuniqueclassmembernames

# 3. Remoção de Logs em Release
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
    public static *** i(...);
    public static *** w(...);
    public static *** e(...);
}

# 4. Manter entradas essenciais (Android & Compose)
-keep class com.acessolivre.launcher.MainActivity { *; }
-keep class com.acessolivre.launcher.DataStoreManager { *; }

# Manter modelos de dados para evitar quebra na serialização do DataStore/Gemini
-keepclassmembers class com.acessolivre.launcher.AppInfo { *; }
-keepclassmembers class com.acessolivre.launcher.ManualContact { *; }
-keepclassmembers class com.acessolivre.launcher.AccessibilityState { *; }

# Jetpack Compose specific rules
-keepclassmembers class androidx.compose.runtime.Recomposer {
    private void runRecomposeAndApplyChanges(***);
}

# 5. Redução de tamanho (Remover atributos de debug não essenciais)
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontwarn androidx.**
-dontwarn com.google.ai.**
