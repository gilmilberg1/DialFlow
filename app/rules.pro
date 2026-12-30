# The number library finds its tables by path at run time.
-keep class com.google.i18n.phonenumbers.** { *; }
# Traces of a crash stay readable without a mapping file. The project is open, there is nothing to hide.
-dontobfuscate
