# Icono 3D

`scene.html` es el modelo 3D de la maid (Three.js, con sombreado tipo anime `MeshToonMaterial` y contornos `OutlineEffect`).
El icono de la app se generó renderizando esta escena con fondo transparente y exportando el resultado como
`ic_launcher_foreground.png` en cada carpeta `mipmap-*`. El fondo es `drawable/ic_launcher_background.xml`.
No es necesario para compilar la app; solo sirve para volver a generar o cambiar el icono.
