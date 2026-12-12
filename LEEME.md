# Traductor de pantalla (Android)

## Compilar e instalar
1. Instalá Android Studio en tu compu y abrí esta carpeta (File > Open).
2. Esperá a que termine "Gradle sync" (descarga dependencias la primera vez).
3. Conectá el celular con la depuración USB activada y tocá Run ▶.
   O bien: Build > Build APK(s) y pasá `app/build/outputs/apk/debug/app-debug.apk` al celular.

## Uso
1. Abrí "Traductor de pantalla" y tocá **Iniciar traductor**.
2. Dale el permiso "Mostrar sobre otras apps" y aceptá la grabación de pantalla (elegí "Pantalla completa").
3. Aparece la burbuja **文A**. Tocala sobre cualquier app y la traducción se dibuja encima del texto.
   Tocá la traducción para cerrarla. Arrastrá la burbuja para moverla.
4. Para cerrarlo: "Detener" en la notificación.

Traduce al idioma del celular (o a español). Todo corre en el teléfono; solo usa internet
la primera vez que encuentra cada idioma, para descargar su modelo (~30 MB).

## Limitaciones
- Reconoce alfabeto latino (inglés, francés, portugués, alemán, etc.). Chino/japonés/coreano requieren agregar otro reconocedor de ML Kit.
- Si girás la pantalla, detenelo y volvé a iniciarlo.
- Las apps protegidas (bancos, Netflix) se capturan en negro, y no hay traducción ahí.
