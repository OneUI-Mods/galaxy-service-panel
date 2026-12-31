# Galaxy Service Panel

[日本語](../README.md) · [English](../README.en.md) · [한국어](README.ko.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · [Русский](README.ru.md) · [Português (Brasil)](README.pt-BR.md) · [Bahasa Indonesia](README.id.md) · [Türkçe](README.tr.md) · [**Español**](README.es.md)

Galaxy Service Panel es un módulo de Vector que hace más legible Samsung Service Mode. Para abrir Service Mode, marca `*#0011#` en el teclado de la aplicación Teléfono de Samsung.

## Requisitos

- Un dispositivo Galaxy con Android 15–17 (`arm64-v8a`, `minSdk = 35`, `targetSdk = 37`)
- Vector con soporte para libxposed API 102

Probado en un Galaxy S26 Ultra con Android 17. El módulo aplica el formato únicamente cuando coinciden el diseño de Service Mode y las clases y métodos necesarios; las pantallas no compatibles conservan el diseño original.

## Instalación y uso

1. Instala el APK de lanzamiento firmado desde [OneUI Mods Manager](https://github.com/OneUI-Mods/OneUIModsManager) o [Releases](https://github.com/OneUI-Mods/galaxy-service-panel/releases).
2. En Vector, activa Galaxy Service Panel y selecciona **Service mode RIL** como objetivo.
3. Carga el módulo en el proceso telefónico tras la instalación y después de cada actualización. También admite recarga en caliente (hot reload) de Vector cuando Service Mode está cerrado.
4. Marca `*#0011#` en el teclado de la aplicación Teléfono de Samsung.

Service Mode comparte proceso con las funciones de telefonía. Si necesitas recargar el proceso, hazlo cuando una breve interrupción en llamadas o conectividad no suponga un problema.

## Visualización de Service Mode

- Agrupa los valores de diagnóstico en SIM y conexión, LTE (4G) y NR (5G), ajustando el salto de línea al ancho de la pantalla y al tamaño del texto.
- La pestaña **Texto original** muestra los números de línea y el texto sin modificar; mantén pulsada una fila y elige **Copiar** para copiarla.
- Las acciones del menú original y las actualizaciones en vivo siguen funcionando con normalidad.

### Compatibilidad de texto

El módulo conserva los espacios de no separación y caracteres similares para evitar que desaparezcan líneas o se pierdan caracteres.

## Apariencia y ajustes

Los ajustes de Galaxy Service Panel admiten temas claro y oscuro de Material 3 y los 10 idiomas compatibles. Puedes cambiar el idioma en cualquier momento desde el menú **Idioma** de la barra superior.

- **Visualización** — activa o desactiva el formato, ajusta el tamaño del texto (12–20 sp) y alterna los colores dinámicos (Material You) en dispositivos compatibles; si está desactivado o no es compatible, se usa el tema azul estándar.
- **Vista previa** — permite comprobar el diseño con datos de ejemplo.
- **Acerca de** — muestra el estado del módulo y abre **Licencias de código abierto** en pantalla completa para buscar y copiar el texto de las licencias.

## Idiomas compatibles

La aplicación es compatible con los siguientes 10 idiomas:

- 日本語 / English / 한국어 / 简体中文 / 繁體中文 / Русский / Português (Brasil) / Bahasa Indonesia / Türkçe / Español

Puedes cambiar el idioma mediante el **selector de idioma integrado** en el menú de la barra superior (todos los 10 idiomas + Idioma del sistema) o desde **Ajustes → Aplicaciones → Idiomas de las aplicaciones** en Android 13 y posteriores (`android:localeConfig`).

## Primer desbloqueo tras el arranque

La inicialización que depende de ajustes o resultados en caché espera al primer desbloqueo tras encender el dispositivo. Escucha el evento de desbloqueo de Android sin sondeos ni servicios residentes; volver a bloquear no repite la inicialización y mantiene el ahorro de energía y la seguridad con la pantalla apagada.

## Protección contra fallos

Ante errores de formato se restaura el diseño original. La protección compartida contra fallos (`PhoneGuard`, basada en `xposed-runtime-kit`) desactiva automáticamente el formato tras **tres fallos en dos minutos** mientras la pantalla formateada está visible, excluyendo ANR en segundo plano no relacionados, recargas manuales y cierres por causa desconocida.

La protección se restablece automáticamente si cambia la versión del módulo, la versión de la aplicación objetivo o la huella de compilación del sistema (`Build.FINGERPRINT`). También puede reactivarse manualmente desde **Borrar protección y activar** en la pestaña **Acerca de**.

Para mantener fluido el hilo principal, `PhoneGuard` ejecuta escrituras en disco y comprobaciones de estado en un hilo en segundo plano dedicado. Además, utiliza el `InlineDeoptimizer` compartido para evitar que la inserción en línea (inlining) de ART impida aplicar hooks.

## Compatibilidad tras actualizaciones

Tras actualizar la aplicación objetivo, abre Galaxy Service Panel una vez, espera a que termine la preparación y vuelve a abrir Service Mode. No se requiere ninguna otra aplicación de OneUI Mods.

Los resultados de descubrimiento de DexKit se almacenan en caché en almacenamiento privado por generación (módulo, app objetivo, sistema operativo y demás parámetros) y se reutilizan sin volver a escanear mientras la generación no cambie. Las funciones sin coincidencia única se omiten; no se garantiza compatibilidad con todas las actualizaciones del sistema o de la app.

## Limitaciones

El módulo modifica únicamente la visualización. No altera ajustes de módem, frecuencias, configuración de SIM ni intervalos de actualización de diagnóstico. No guarda ni transmite valores de diagnóstico y nunca reinicia automáticamente el proceso telefónico ni el dispositivo.

## Optimizaciones del APK de lanzamiento

La compilación de lanzamiento usa R8 para reducir código DEX y recursos e incluye solo bibliotecas nativas `arm64-v8a` y los recursos de los 10 idiomas compatibles, reduciendo el tamaño del APK y la memoria ocupada por el DEX residente en el proceso telefónico.

## Desarrollo y licencias

Consulta la [guía para desarrolladores (japonés)](development.md) y el [entorno de compilación](build-environment.md) para ver compilación, arquitectura y verificación. Informa de problemas en [Issues](https://github.com/OneUI-Mods/galaxy-service-panel/issues) indicando modelo del dispositivo, versiones del sistema y de la app objetivo y pasos para reproducirlo.

Consulta [LICENSE](../LICENSE) para la licencia del módulo y los avisos de terceros integrados o incluidos en la app para las dependencias. No es una aplicación oficial de Samsung.

[Catálogo de apps de OneUI Mods](https://github.com/OneUI-Mods)

## Apoya el desarrollo

Si este proyecto te resulta útil, puedes apoyar mi trabajo a través de [GitHub Sponsors](https://github.com/sponsors/ryuya0124).

[![Apoya el desarrollo](https://img.shields.io/badge/Sponsor-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/ryuya0124)
