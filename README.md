# TV Player Pro

Reproductor de TV en vivo para **Android TV, Google TV, Fire TV y TV Box**, hecho para usarse con el control remoto. Nativo en Kotlin y Jetpack Compose, con guía de programación, favoritos, películas y series.

**[⬇ Descargar el APK](https://github.com/trinidadretm-debug/tv-player-pro/releases/latest)** · Android 8.0 o superior

![Pantalla de inicio](docs/capturas/inicio.jpg)

| | |
|:---:|:---:|
| ![TV en vivo](docs/capturas/en-vivo.jpg) | ![Lista de canales](docs/capturas/canales.jpg) |
| TV en vivo | Lista rápida de canales |
| ![Guía de programación](docs/capturas/guia.jpg) | ![Películas y series](docs/capturas/peliculas.jpg) |
| Guía de programación | Películas y series |
| ![Opciones de reproducción](docs/capturas/opciones.jpg) | ![Ajustes](docs/capturas/ajustes.jpg) |
| Audio, subtítulos y temporizador | Ajustes |

## Qué hace

**Ver TV**
- Reproduce HLS, MPEG-TS y MP4, y se reconecta solo cuando se corta la señal.
- Si la dirección de un canal falla, pasa automáticamente a otra de respaldo.
- Cambia de canal con las flechas o escribiendo su número.
- Elige audio, subtítulos y formato de imagen.
- Temporizador de apagado.

**Encontrar qué ver**
- Guía de programación (XMLTV) por horas, con avisos antes de que empiece un programa.
- Buscador que ignora acentos, categorías, recientes y favoritos que puedes ordenar.
- Revisa los canales y oculta los que están caídos.

**Tus listas**
- Listas M3U/M3U8 por dirección o desde un archivo.
- Cuentas **Xtream Codes**, con sus películas y series; recuerda por dónde ibas.
- Copia de seguridad de los favoritos en un archivo.

**En familia**
- Control parental: las categorías que bloquees desaparecen hasta escribir el PIN.

## Instalar

1. Descarga el APK de la [última versión](https://github.com/trinidadretm-debug/tv-player-pro/releases/latest).
2. Ábrelo en el televisor y acepta instalar aplicaciones de origen desconocido.

Desde la versión 1.0.35, la app avisa cuando hay una versión nueva, la descarga y abre el instalador: solo tienes que confirmar. También puedes buscarla en **Configuración → Sistema**.

En un Fire TV, o desde un ordenador, también puedes instalarlo por ADB:

```bash
adb connect <IP_DEL_TELEVISOR>:5555
adb install -r TV-Player-Pro-<VERSION>.apk
```

## Control remoto

| Botón | Viendo la TV |
| :--- | :--- |
| **▲ / ▼**, CH+ / CH− | Canal siguiente / anterior |
| **◀** | Lista de canales |
| **▶** | Guía del canal |
| **OK** | Mostrar los controles (Favorito, Fuente, Más, Menú...) |
| **0 – 9** | Ir al canal con ese número |
| **Atrás** | Cerrar lo que esté abierto; dos veces para salir |
| **Play / Pausa** | Pausar o continuar |

En **Películas y series**: OK pausa, ◀ ▶ avanzan y ▲ abre audio y subtítulos.
En **Favoritos**: mantén pulsado OK para mover un canal con las flechas.
En la **Guía**: OK sobre un programa futuro pone o quita su aviso.

## Compilar

Necesitas JDK 17 y el SDK 35 de Android.

```bash
./gradlew assembleDebug        # APK de pruebas
./gradlew testDebugUnitTest    # pruebas
./gradlew assembleRelease      # APK optimizado
```

Para firmar el APK final crea `keystore.properties` en la raíz (no se sube al repositorio):

```properties
storeFile=firma/tu-clave.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

<details>
<summary>Estructura del código</summary>

```text
app/src/main/java/com/dual/iptvplayer/
├── DualIptvApp.kt                   # Inicialización de la aplicación, Coil y Room
├── MainActivity.kt                  # Ventana TV fullscreen y eventos de control remoto
│
├── data/
│   ├── database/
│   │   ├── AppDatabase.kt           # Base de datos SQLite Room con índices
│   │   └── dao/                     # PlaylistDao, ChannelDao, EpgDao, FavoriteDao, HistoryDao
│   ├── model/                       # Entidades Room y modelos de estado UI
│   ├── preferences/                 # DataStore Preferences (Configuración de usuario)
│   └── repository/                  # Repositorios reactivos con Kotlin Flow
│
├── player/
│   ├── ExoPlayerManager.kt          # Wrapper Media3 ExoPlayer con buffer adaptativo
│   ├── PlayerViewModel.kt           # Manejador de estado de reproducción y temporizador OSD
│   ├── KeyEventHandler.kt           # Mapeo nativo de teclas de control remoto
│   ├── ChannelSources.kt            # Direcciones de respaldo de cada canal
│   └── ChannelHealthChecker.kt      # Revisión de canales caídos
│
├── playlist/
│   ├── M3UParser.kt                 # Parser streaming regex/línea para listas gigantes
│   ├── XtreamClient.kt              # Cuentas Xtream: canales, películas y series
│   └── PlaylistSyncManager.kt       # Descarga HTTP OkHttp y sincronización por lotes
│
├── epg/
│   ├── XMLTVParser.kt               # Parser XmlPullParser para XMLTV y archivos .xml.gz
│   └── EpgSyncManager.kt            # Descarga y actualización periódica de la guía
│
├── ui/
│   ├── theme/                       # Paleta oscura, glassmorphism azul y tipografía TV
│   ├── components/                  # Componentes TV reutilizables con foco D-Pad
│   ├── dashboard/                   # Dashboard principal y barra lateral animada
│   ├── live/                        # Reproductor a pantalla completa, OSD y menús rápidos
│   ├── epg/                         # Matriz visual de programación EPG por horas
│   ├── playlists/                   # Gestión completa de listas IPTV
│   ├── categories/                  # Explorador dinámico por categorías
│   ├── favorites/                   # Canales favoritos del usuario
│   ├── history/                     # Historial de reproducción
│   ├── search/                      # Buscador con teclado TV virtual
│   ├── vod/                         # Películas y series, con su reproductor
│   ├── settings/                    # Ajustes del reproductor, buffer y sistema
│   └── splash/                      # Pantalla de carga animada y arranque automático
│
└── navigation/
    ├── Screen.kt                    # Definición de rutas
    └── AppNavHost.kt                # Navegador de Jetpack Compose
```

</details>

## Sobre los canales

La aplicación no aloja ni retransmite contenido: solo abre direcciones públicas de Internet, reunidas en su mayoría por [iptv-org](https://github.com/iptv-org/iptv), o las listas que tú añadas. Las señales pertenecen a sus emisoras y pueden dejar de funcionar o estar limitadas por país. Si eres titular de una señal y quieres que se retire, abre una *issue*.

## Licencia

[MIT](LICENSE)
