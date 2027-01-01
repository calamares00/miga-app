# Política de privacidad de Miga

Última actualización: 1 de enero de 2027.

Miga es una app de recetario familiar y lista de la compra. Este documento explica qué datos maneja la app, adónde van y qué control tienes sobre ellos.

## Resumen

- **Tus datos viven en tu dispositivo.** Miga no tiene cuentas de usuario y tus recetas no se guardan en servidores del desarrollador, salvo los enlaces cifrados que tú crees para compartir (ver más abajo).
- **Sin analítica, publicidad ni rastreo.** La app no incluye SDKs de terceros para medir el uso, mostrar anuncios o identificarte.
- **Las conexiones a internet son opcionales.** Solo ocurren cuando usas una función que las necesita: la IA con tu propia clave, Open Food Facts, el catálogo de packs, importar desde una web o un servidor de sincronización que alojas tú.
- **No vendemos ni compartimos datos** con fines comerciales.

## Qué datos guarda la app y dónde

Recetas, libros, fotos, notas personales, categorías, etiquetas, equipamiento de cocina, valoraciones, listas de la compra, plantillas, supermercados y ajustes se guardan **en el almacenamiento interno de tu dispositivo**.

Las claves de API de Google Gemini, Anthropic, OpenAI, DeepSeek, Mistral, Groq u OpenRouter (y la del servidor compatible con OpenAI que configures) que introduzcas se guardan solo en tu dispositivo, **cifradas** con una clave del almacén seguro de Android que no sale del teléfono, y se usan únicamente para llamar al proveedor que elijas. Con **Conectar con OpenRouter** inicias sesión en la web de OpenRouter (Miga no ve tu contraseña); OpenRouter vuelve a una página de miga.calamares.org con un código de un solo uso que la página pasa a la app sin guardarlo ni enviarlo a ningún sitio, y la app lo cambia por una clave directamente con OpenRouter.

Si tienes activada la copia de seguridad de Android, el sistema puede incluir estos datos (recetas, fotos y ajustes) en la copia gestionada por tu cuenta de Google, como con cualquier otra app. Miga no tiene acceso a esa copia. Las claves de API van cifradas y no se pueden leer en otro dispositivo: al restaurar en un móvil nuevo tendrás que volver a introducirlas.

## Permisos

- **Internet**: solo para las conexiones descritas en la sección siguiente.
- **Micrófono**: para dictar pasos de receta y artículos de la lista. El reconocimiento lo hace el servicio de voz de Android en el idioma que elijas; Miga recibe el texto, no el audio, y no lo guarda.
- **Cámara**: para escanear códigos de barras de productos y códigos QR de listas o invitaciones. La imagen se procesa en el dispositivo y no se guarda ni se envía. Las fotos de recetas se hacen con la app de cámara del sistema; Miga solo recibe el archivo resultante.
- **Notificaciones**: para mostrar el progreso de una tarea de IA que sigue trabajando cuando sales de la app o apagas la pantalla, y para avisarte cuando termina, y para el aviso de los temporizadores del modo cocina. Puedes negarlo; la tarea se completa igualmente.
- **Alarmas exactas**: para que los temporizadores del modo cocina suenen a su hora aunque la pantalla esté apagada. Si no lo permites, pueden sonar con algo de retraso.
- **Servicio en primer plano**: mantiene viva una tarea de IA en curso mientras está en segundo plano. Solo funciona mientras dura esa tarea y siempre muestra su notificación.
- **Biometría**: si activas el bloqueo, la verificación la hace Android. Miga solo recibe un "sí" o un "no"; nunca ve tu huella ni tu rostro.

## Conexiones de red y con quién se comparten datos

Todas se inician por una acción tuya o por una función que has activado. Ninguna pasa por un servidor del desarrollador de Miga: no existe tal servidor.

1. **Funciones de IA (opcionales, con tu propia clave).** Se envía al proveedor que configures (**Google Gemini**, **Anthropic Claude**, **OpenAI**, **DeepSeek**, **Mistral**, **Groq** u **OpenRouter**, que a su vez lo reenvía al proveedor del modelo que elijas; o el **servidor compatible con OpenAI** cuya dirección escribas, que puede ser tuyo) lo necesario para cada función:
   - **Recetas desde fotos**: las fotos que elijas. El recorte de la foto del plato se hace después en tu dispositivo.
   - **Mejorar una foto**: la foto que eliges. El asistente solo propone ajustes de color, brillo y nitidez, que se aplican en tu dispositivo.
   - **Recetas desde una web**: el texto de la página.
   - **Recetas de vídeos de YouTube** (cuando ni la descripción ni la web enlazada traen la receta en el formato estándar): con Gemini, la dirección del vídeo, que Google analiza (lo que se dice y lo que se ve), junto con su título y descripción; con otros proveedores, solo la descripción o el texto de la web enlazada.
   - **Recetas de vídeos de Instagram** (cuando el texto de la publicación no trae la receta): ese texto y el audio del vídeo, que escucha Gemini o transcribe el servicio de voz a texto de OpenAI, Groq o Mistral. Claude, DeepSeek y OpenRouter no lo reciben.
   - **Buscar receta con IA**: el nombre y la descripción del plato.
   - **Valoración de salud, estimación nutricional y sustitutos**: los ingredientes y pasos de la receta.
   - **Mejorar recetas** (una o varias): el nombre, los ingredientes, los pasos y las notas de cada receta.
   - **Limpiar contenido**: los nombres de tus categorías, equipamiento, etiquetas, ingredientes y categorías de productos, cuántas recetas usan cada uno y los que trae la app.
   - **Limpieza del texto dictado**: el texto que has dictado.
   - **Ideas**: un resumen de tus recetas (nombre, categoría, etiquetas, tiempo, ingredientes principales, equipamiento, si es favorita y cuántas veces la has cocinado), las opciones que elijas, tu pregunta y las preguntas anteriores de esa conversación.

   Los proveedores se usan en el orden de prioridad que elijas: si uno falla o no puede leer imágenes, se envía la misma petición al siguiente. El tratamiento de esos datos está sujeto a las condiciones de cada proveedor asociadas a tu clave (algunos modelos gratuitos de OpenRouter pueden usar las peticiones para entrenar; DeepSeek procesa y guarda los datos en servidores de la República Popular China; Mistral los procesa en la Unión Europea; con un servidor propio, los datos solo van a él). Sin clave configurada no se envía nada. La lista de modelos de OpenRouter se descarga de su catálogo público, sin enviar datos tuyos; la de Gemini, Claude, OpenAI, DeepSeek, Mistral, Groq y el servidor personalizado se pide a cada proveedor con tu clave, sin enviar ningún otro dato. Puedes desactivar todas las funciones de IA, o solo la valoración de salud o la estimación nutricional automáticas, en Ajustes → Inteligencia artificial. El contenido generado con IA se marca en la app, puede contener errores y se puede reportar.
2. **Open Food Facts.** Al escanear un código de barras o buscar un producto por nombre se envía ese código o ese texto a Open Food Facts (base de datos abierta, sin cuenta) para obtener el nombre, la foto y la ficha del producto. Las fotos de producto se descargan de sus servidores. Datos de Open Food Facts bajo licencia ODbL.
3. **Catálogo de packs de recetas.** Al abrir el catálogo o instalar un pack se descargan un listado público y el archivo del pack desde miga.calamares.org (o desde el catálogo alternativo que configures). No se envían datos tuyos.

   Con el catálogo oficial, la app también lee de miga-stats.calamares.org cuántas veces se ha instalado cada pack y, cuando instalas uno nuevo (no al actualizarlo), envía allí solo el identificador del pack para sumar una instalación. No se envía ningún dato tuyo ni de tu dispositivo. Para contar cada instalación una sola vez al día, el servidor guarda una huella cifrada de la fecha, tu dirección IP y el pack, que no permite recuperar la IP y se borra cada día; solo se conservan totales por pack y día. Puedes desactivarlo en Ajustes → Packs de recetas → Contribuir al contador de instalaciones.
4. **Servidor de sincronización propio (opcional).** Si añades una conexión a un servidor que alojas tú (miga-server), los libros, recetas y fotos que vincules y, si lo activas, la lista de la compra (con el nombre que pongas como autor) se envían solo a ese servidor. La app sincroniza al abrirse, periódicamente en segundo plano y cada pocos segundos mientras ves una lista compartida. Las invitaciones por QR contienen la dirección del servidor, el espacio compartido y un token de acceso: quien escanee el código puede leer y modificar ese espacio. Si el servidor usa http:// fuera de tu red local, la app te avisa de que la conexión no está cifrada. Con cada petición la app envía a tu servidor la marca y el modelo del móvil (por ejemplo «Google Pixel 8», sin ningún identificador del aparato) para que su administrador sepa desde qué móvil se conecta cada uno; si el servidor lo pregunta y lo escribes, también el nombre que le digas («¿Cómo te llamas?»). Los libros que dejes «En línea» se consultan bajo demanda: la app envía a tu servidor lo que buscas y filtras en ellos y le pide las recetas que abres; guarda en el móvil las últimas recetas abiertas y las que descargues para usarlas sin conexión. Tus favoritas y valoraciones de esas recetas se quedan en el móvil.
5. **Importar desde una URL.** La app descarga la página que indiques y, si trae la receta en formato estándar (schema.org), también su foto. Solo si no lo trae y usas IA, envía el texto de la página al proveedor elegido (ver punto 1). Con una publicación de Instagram descarga además su versión para insertar en webs (para la foto sin el botón de reproducir) y, si el texto no trae la receta y tu proveedor admite audio, el vídeo: de él saca solo el audio, y el vídeo se borra en cuanto termina. Con un vídeo de YouTube descarga su página pública (o, si no se puede, sus datos básicos de YouTube: título, canal y miniatura), su miniatura y, si la descripción enlaza a la web del autor, esa página; el vídeo no se descarga. Si sigues canales de YouTube, perfiles de Instagram o webs de recetas en **Favoritos**, al abrir Favoritos o uno de ellos (como mucho una vez por hora, o cuando pulsas Actualizar) la app descarga su página pública, sus últimas publicaciones (el feed público del canal; la versión para insertar en webs del perfil; el feed de la web y, si la web usa WordPress, su API pública, también para «Ver más recetas» y para buscar en ella) y sus miniaturas. Lo que escribes al buscar en una web se envía solo a esa web. Lo que sigues y guardas se queda en tu móvil.
6. **Reportes y contacto.** Si reportas un contenido generado con IA o informas de un problema, la app abre tu correo con el mensaje para miga@calamares.org ya escrito; tú decides si lo envías.

## Informe de fallos

Si la app se cierra de forma inesperada, se guarda un informe de texto (versión de la app, modelo del dispositivo, versión de Android y traza del error) **solo en tu dispositivo**. Al volver a abrirla puedes verlo, compartirlo tú mismo o descartarlo. No se envía nada automáticamente ni se usan servicios como Crashlytics o Sentry.

## Exportar y compartir

Exportar (JSON, ZIP, PDF), compartir recetas o listas y las copias de seguridad usan el selector estándar de Android. Tú eliges el destino; Miga no envía esos archivos por su cuenta.

Si proteges una copia de seguridad con contraseña, se cifra en tu dispositivo con AES-256-GCM y una clave derivada de la contraseña (PBKDF2). La contraseña no se guarda ni se envía a ningún sitio; sin ella nadie, tampoco el desarrollador, puede abrir la copia.

Al compartir un libro o una receta como archivo («Compartir libro», «Compartir receta») no se incluyen tus favoritos, valoraciones ni notas del diario. Sí se incluye el nombre que pongas en Ajustes → Tu nombre (o el que escribas al compartir), para que quien lo reciba vea «Compartido por …»; puedes compartir sin nombre.

Con «Compartir enlace», el libro o la receta (con ese nombre) se cifra en tu dispositivo (AES-256-GCM) con una clave aleatoria y se sube cifrado a miga-share.calamares.org, donde se guarda 7 días y después se borra solo. La clave va únicamente en el propio enlace, tras el símbolo #, que los navegadores no envían al servidor: ni el servidor ni el desarrollador pueden leer el libro, solo quien tenga el enlace completo. Para limitar el número de enlaces por día, el servidor guarda una huella cifrada de la fecha y la dirección IP que se borra cada día.

## En iPhone y iPad

La app para iPhone y iPad maneja los mismos datos y hace las mismas conexiones. Cambia lo que depende del sistema:

- **Dictado**: el reconocimiento lo hace el servicio de voz de Apple. Cuando el idioma lo permite se hace en el propio dispositivo; si no, el audio se envía a Apple para convertirlo en texto. Miga recibe el texto, no guarda el audio y te pide permiso para el micrófono y para el reconocimiento de voz.
- **Cámara**: los códigos de barras y QR se leen en el dispositivo; la imagen no se guarda ni se envía.
- **Face ID o Touch ID**: si activas el bloqueo, la verificación la hace el sistema. Miga solo recibe un "sí" o un "no".
- **Claves de API**: se cifran con una clave guardada en el llavero del dispositivo.
- **Avisos**: solo los de los temporizadores del modo cocina.
- **Copias del sistema**: la copia de iCloud o la que hagas en un ordenador puede incluir los datos de la app, como con cualquier otra. Miga no tiene acceso a esa copia.
- **Copia automática y sincronización**: la carpeta de la copia la eliges tú en Archivos. El sistema decide cuándo deja trabajar a la app en segundo plano; Miga hace entonces la copia o sincroniza con tu servidor, o al abrirla.
- **Informe de fallos**: Miga no guarda un informe propio. Los datos de diagnóstico los gestiona el sistema según tus ajustes.

## Conservación y borrado

Los datos se conservan mientras tengas la app instalada. Puedes:

- borrar recetas, libros, listas y plantillas desde la app;
- quitar tus claves de IA en Ajustes;
- eliminar conexiones de sincronización (los datos que ya estén en tu servidor dependen de ti como administrador);
- borrarlo todo desinstalando la app o limpiando sus datos desde los ajustes de Android.

## Menores de edad

Miga no está dirigida a menores de 13 años y no recopila datos que permitan conocer la edad de quien la usa.

## Cambios en esta política

Los cambios se publican en este mismo documento, junto con su fecha de actualización. La versión vigente es siempre la que incluye la app, en Ajustes → Acerca de → Política de privacidad.

## Contacto

Para preguntas sobre privacidad escribe a **miga@calamares.org** (también desde Ajustes → Ayuda y soporte → Informar de un problema).
