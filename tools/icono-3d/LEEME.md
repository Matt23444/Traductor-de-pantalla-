# Icono 3D

- `scene.html`: modelo 3D de la maid (Three.js) con sombreado suave y reflejos (el que usa el icono actual).
- `scene-cel-shading.html`: el mismo modelo con sombreado tipo anime por bandas y contornos (alternativa).

El icono de la app se generó renderizando la escena con fondo transparente y exportando el resultado como
`ic_launcher_foreground.png` en cada carpeta `mipmap-*`. El fondo es `drawable/ic_launcher_background.xml`.
No es necesario para compilar la app; solo sirve para volver a generar o cambiar el icono.
