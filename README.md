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

Al abrir la app aparece un **menú con dos opciones independientes** (puedes usar una, la otra o las dos a la vez):

- **📺 Traducir pantalla** (inglés → español): la lente flotante.
- **🎤 Traducir con micrófono** (español → inglés en voz alta): el círculo flotante.
- **Detener todo** apaga ambas.

Traducir pantalla:

1. Pulsa «Abrir traductor de pantalla».
2. Activa «Mostrar sobre otras apps» cuando lo pida y vuelve a elegir la opción.
3. Permite la captura de pantalla y elige **«Toda la pantalla»**.
4. Arrastra el recuadro azul sobre el texto en inglés y déjalo quieto medio segundo.
5. El botón ✕ de la lente cierra solo este modo.

## Traducción automática

Pulsa **AUTO** (arriba a la izquierda de la lente). Se pone verde y, cada 1,5 segundos por defecto, la app
vuelve a leer el texto bajo la lente y actualiza la traducción si cambió. Vuelve a pulsarlo para desactivarlo.
El botón azul de al lado cambia la velocidad: 0,5 / 1 / 1,5 / 3 segundos.
Gasta más batería mientras está activo, sobre todo en la velocidad más rápida.

## Micrófono: hablas en español, suena en inglés

Elige «Abrir traductor de micrófono» en el menú. Aparece un círculo flotante 🎤 (puedes arrastrarlo). Tócalo y habla en español. Cuando haces una pausa
de un par de segundos, la app traduce lo que dijiste y lo dice en inglés en voz alta; luego vuelve a escuchar.
Gris = apagado, rojo = escuchando, azul = traduciendo/hablando. Tócalo otra vez para apagarlo, o **mantenlo presionado** para cerrar este modo.

- Necesita el permiso del micrófono (la app lo pide al elegir esta opción). Para traducir pantalla ya no hace falta.
- Arriba de la pantalla aparece un cartel que dice qué está pasando ("Habla ahora", "Dijiste: …", "Traduciendo…", la frase en inglés) y, si algo falla, el motivo exacto.
- Si no se oye nada: sube el volumen multimedia, revisa que el teléfono tenga una voz en inglés instalada (Ajustes > Sistema > Idioma > Salida de texto a voz) y que la primera traducción se haga con internet.
- El reconocimiento de voz de Google necesita internet. La traducción descarga el idioma la primera vez (unos 30 MB).
- La app espera a que termine de hablar para volver a escuchar, así no se oye a sí misma.
- Si tu teléfono no tiene voz en inglés instalada, ve a Ajustes → Idioma → Salida de texto a voz y descarga «Inglés».

## Icono

Maid anime original en 3D (modelada con Three.js y renderizada a imagen), como icono adaptable
que se ve bien en círculo, cuadrado o gota. El modelo está en `tools/icono-3d/` por si quieres cambiarla.

## Notas

- La primera vez descarga el idioma (unos 30 MB); después funciona sin internet.
- El OCR funciona mejor con texto nítido y de tamaño normal. Ajusta el tamaño de la lente con ◢.
- Para cerrar: ✕ de la lente (pantalla), pulsación larga en el 🎤 (micrófono), «Detener todo» en el menú o en la notificación.
