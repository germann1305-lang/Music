# Reproductor de música local (Android)

Reproductor para los archivos de audio guardados en el teléfono. Sin streaming.

- Biblioteca por canciones, álbumes, artistas y carpetas, con búsqueda
- Reproducción en segundo plano con controles en notificación y pantalla de bloqueo
- Aleatorio, repetir (todo / una), velocidad de reproducción
- Pausa automática al desconectar audífonos

Cada push a `main` compila el APK con GitHub Actions y lo publica en **Releases**.

## Inicio (launcher)

Pantalla de inicio minimalista que combina con el Reproductor (módulo `launcher/`, paquete `com.local.inicio`):
reloj grande, apps fijadas como texto, lista de apps con búsqueda y la canción actual del Reproductor
con su portada, colores y onda. Se publica como `Inicio-v0.1.N.apk` en la misma Release.
