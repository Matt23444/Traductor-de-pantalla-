# Traductor de Pantalla (inglés → español)

App Android con una **lente flotante**: la arrastras sobre texto en inglés, la dejas quieta un instante
y aparece encima una ventana con la traducción al español.

## Cómo conseguir el APK (sin instalar nada en tu PC)

1. En GitHub, crea un repositorio nuevo (por ejemplo `TraductorPantalla`).
2. Sube **todo el contenido de esta carpeta** (incluida la carpeta oculta `.github`).
   - Desde la web: «Add file» → «Upload files» y arrastra todo. Si la carpeta `.github` no se sube
     con arrastrar y soltar, crea el archivo `.github/workflows/build.yml` con «Create new file»
     y pega su contenido.
3. Abre la pestaña **Actions**. Se ejecuta «Compilar APK» solo (tarda 4–8 minutos).
   Si no arranca, entra al flujo y pulsa **Run workflow**.
4. Cuando termine, abre la ejecución y descarga **TraductorPantalla-APK** (abajo, en «Artifacts»).
   Descomprime el ZIP y obtendrás `app-debug.apk`.
5. Instálalo en el teléfono (permite «instalar apps desconocidas» si lo pide).

## Uso

1. Abre la app y pulsa «Iniciar traductor».
2. Activa «Mostrar sobre otras apps» cuando lo pida y vuelve a pulsar el botón.
3. Permite la captura de pantalla y elige **«Toda la pantalla»**.
4. Arrastra el recuadro azul sobre el texto en inglés y déjalo quieto medio segundo.

## Traducción automática

Pulsa **AUTO** (arriba a la izquierda de la lente). Se pone verde y, cada 1,5 segundos por defecto, la app
vuelve a leer el texto bajo la lente y actualiza la traducción si cambió. Vuelve a pulsarlo para desactivarlo.
El botón azul de al lado cambia la velocidad: 0,5 / 1 / 1,5 / 3 segundos.
Gasta más batería mientras está activo, sobre todo en la velocidad más rápida.

## Notas

- La primera vez descarga el idioma (unos 30 MB); después funciona sin internet.
- El OCR funciona mejor con texto nítido y de tamaño normal. Ajusta el tamaño de la lente con ◢.
- Para cerrar: botón ✕ de la lente o «Detener» en la notificación.
