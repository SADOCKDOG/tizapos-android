<?php

declare(strict_types=1);

/*
 * Recibe la carta que envía la caja y la deja en carta.json, que es lo que lee la página.
 *
 * POST con el JSON de CartaPublica (CartaPublica.kt) y dos cabeceras:
 *   X-Carta-Numero  entero positivo de hasta 18 cifras, mayor que el del último envío aceptado
 *   X-Carta-Firma   hex(HMAC-SHA256(clave, numero + "\n" + cuerpo)), en minúsculas
 *
 * 200 aceptada · 401 firma o cabeceras · 405 método · 409 número atrasado · 413 tamaño · 422 forma · 500 interno ·
 * 503 ocupado (reintentar).
 *
 * El disco del hosting está en red (NFS) y allí flock no excluye. Por eso:
 *   - el cerrojo es una carpeta, .carta.cerrojo, porque mkdir sí es atómico;
 *   - cada petición escribe en temporales suyos, .carta.tmp.*, y los renombra ya completos: aunque el cerrojo fallase,
 *     carta.json sería siempre una carta entera.
 *
 * Nada de lo que quede a medias necesita que alguien entre en el servidor. Un cerrojo abandonado se toma pasado un
 * minuto y los temporales se borran a los diez. El último número está en dos sitios, carta.json y .carta.numero, y
 * vale el mayor que se pueda leer: si uno se daña, el otro sigue parando los repetidos y el siguiente envío repone los
 * dos. Si no se puede leer ninguno, se acepta cualquier número: es peor quedarse parado para siempre que admitir una
 * carta antigua, que además tendría que estar bien firmada.
 *
 * El 500 no dice la causa ni la apunta: en un hosting compartido el registro de errores puede quedar dentro de esta
 * misma carpeta. Las causas posibles son que falte clave.php o no tenga una clave válida, o que no se pueda escribir en
 * la carpeta.
 */

error_reporting(E_ALL & ~E_DEPRECATED & ~E_USER_DEPRECATED);
ini_set('display_errors', '0');
ini_set('log_errors', '0');

const TAMANO_MAXIMO = 256 * 1024;
const FICHERO_CARTA = __DIR__ . '/carta.json';
const FICHERO_NUMERO = __DIR__ . '/.carta.numero';
const CERROJO = __DIR__ . '/.carta.cerrojo';
const RELEVO = __DIR__ . '/.carta.relevo.';
const TEMPORAL = __DIR__ . '/.carta.tmp.';

const PATRON_NUMERO = '[1-9][0-9]{0,17}';
/** La de web/pruebas/vector.json, que está publicada. */
const CLAVE_PUBLICA = 'CLAVEDEPRUEBANXVALE23456787J';

const ESPERA_CERROJO_NS = 4_000_000_000;
/** En segundos. Con el cerrojo cogido solo se lee y se renombra: un minuto es que quien lo cogió ya no está. */
const CERROJO_VIEJO = 60;
const ABANDONADO = 600;

const MAX_FAMILIAS = 100;
const MAX_PRODUCTOS = 500;
const MAX_FORMATOS = 50;
const MAX_NOMBRE = 200;
const MAX_DESCRIPCION = 200;
const MAX_CENTIMOS = 999999;
/** El último milisegundo del año 9999. */
const MAX_HORA = 253402300799999;

const ESTADOS_BAR = ['ABIERTO', 'SIN_COCINA', 'CERRADO'];
const ESTADOS_PRODUCTO = ['DISPONIBLE', 'AGOTADO', 'SIN_COCINA', 'NO_AHORA'];
/** Los nombres de NombresAlergeno.kt. */
const ALERGENOS = [
    'Gluten', 'Crustáceos', 'Huevos', 'Pescado', 'Cacahuetes', 'Soja', 'Lácteos', 'Frutos de cáscara', 'Apio',
    'Mostaza', 'Sésamo', 'Dióxido de azufre y sulfitos', 'Altramuces', 'Moluscos',
];

class FormaInvalida extends Exception
{
}

// Un aviso de PHP (disco lleno, permisos) también es un fallo: corta antes de sustituir la carta.
set_error_handler(static function (int $nivel, string $mensaje, string $fichero, int $linea): bool {
    if ((error_reporting() & $nivel) === 0) {
        return false;
    }
    throw new ErrorException($mensaje, 0, $nivel, $fichero, $linea);
});

function responder(int $codigo, array $datos): void
{
    http_response_code($codigo);
    header('Content-Type: application/json; charset=utf-8');
    header('Cache-Control: no-store');
    header('X-Content-Type-Options: nosniff');
    header_remove('X-Powered-By');
    echo json_encode($datos);
    exit;
}

function leerCuerpo(): string
{
    $entrada = fopen('php://input', 'rb');
    // Un byte de más basta para saber que se pasa, diga lo que diga Content-Length.
    $cuerpo = $entrada === false ? false : stream_get_contents($entrada, TAMANO_MAXIMO + 1);
    if ($cuerpo === false) {
        throw new RuntimeException('no se puede leer el cuerpo');
    }
    return $cuerpo;
}

function leerClave(): string
{
    $fichero = __DIR__ . '/clave.php';
    if (!is_file($fichero)) {
        throw new RuntimeException('falta la clave');
    }
    // Un espacio o una línea de más en clave.php no debe salir en la respuesta.
    ob_start();
    $clave = include $fichero;
    ob_end_clean();
    if (!is_string($clave) || preg_match('/\A[A-HJ-NP-Z2-9]{28}\z/', $clave) !== 1 || $clave === CLAVE_PUBLICA) {
        throw new RuntimeException('la clave no es válida');
    }
    return $clave;
}

/** Los campos de un objeto JSON, que tienen que ser exactamente $nombres. */
function campos(mixed $valor, array $nombres): array
{
    if (!($valor instanceof stdClass)) {
        throw new FormaInvalida();
    }
    $campos = get_object_vars($valor);
    if (count($campos) !== count($nombres)) {
        throw new FormaInvalida();
    }
    foreach ($nombres as $nombre) {
        if (!array_key_exists($nombre, $campos)) {
            throw new FormaInvalida();
        }
    }
    return $campos;
}

function lista(mixed $valor, int $minimo, int $maximo): array
{
    if (!is_array($valor) || count($valor) < $minimo || count($valor) > $maximo) {
        throw new FormaInvalida();
    }
    return $valor;
}

function texto(mixed $valor, int $maximo): string
{
    if (!is_string($valor)) {
        throw new FormaInvalida();
    }
    // Caracteres, no bytes, y sin depender de mbstring: se cuentan los bytes que empiezan un carácter UTF-8.
    $longitud = strlen($valor) - (int) preg_match_all('/[\x80-\xBF]/', $valor);
    if ($longitud > $maximo) {
        throw new FormaInvalida();
    }
    return $valor;
}

function nombre(mixed $valor): string
{
    $nombre = texto($valor, MAX_NOMBRE);
    if (trim($nombre) === '') {
        throw new FormaInvalida();
    }
    return $nombre;
}

function entero(mixed $valor, int $maximo): int
{
    if (!is_int($valor) || $valor < 1 || $valor > $maximo) {
        throw new FormaInvalida();
    }
    return $valor;
}

function unoDe(mixed $valor, array $posibles): string
{
    if (!is_string($valor) || !in_array($valor, $posibles, true)) {
        throw new FormaInvalida();
    }
    return $valor;
}

function alergenos(mixed $valor): ?array
{
    // null es «sin revisar», que no es lo mismo que una lista vacía.
    if ($valor === null) {
        return null;
    }
    $alergenos = [];
    foreach (lista($valor, 0, count(ALERGENOS)) as $alergeno) {
        $alergeno = unoDe($alergeno, ALERGENOS);
        if (in_array($alergeno, $alergenos, true)) {
            throw new FormaInvalida();
        }
        $alergenos[] = $alergeno;
    }
    return $alergenos;
}

function formato(mixed $valor): array
{
    $f = campos($valor, ['nombre', 'centimos']);
    return ['nombre' => nombre($f['nombre']), 'centimos' => entero($f['centimos'], MAX_CENTIMOS)];
}

function producto(mixed $valor): array
{
    $p = campos($valor, ['nombre', 'descripcion', 'formatos', 'alergenos', 'estado']);
    return [
        'nombre' => nombre($p['nombre']),
        'descripcion' => texto($p['descripcion'], MAX_DESCRIPCION),
        'formatos' => array_map('formato', lista($p['formatos'], 1, MAX_FORMATOS)),
        'alergenos' => alergenos($p['alergenos']),
        'estado' => unoDe($p['estado'], ESTADOS_PRODUCTO),
    ];
}

function familia(mixed $valor): array
{
    $f = campos($valor, ['nombre', 'fueraDeCarta', 'productos']);
    if (!is_bool($f['fueraDeCarta'])) {
        throw new FormaInvalida();
    }
    return [
        'nombre' => nombre($f['nombre']),
        'fueraDeCarta' => $f['fueraDeCarta'],
        'productos' => array_map('producto', lista($f['productos'], 0, MAX_PRODUCTOS)),
    ];
}

/** La carta, escrita de nuevo solo con lo que se ha comprobado. */
function validar(string $cuerpo): array
{
    try {
        // Sin arrays asociativos: así {} y [] no se confunden.
        $valor = json_decode($cuerpo, false, 16, JSON_THROW_ON_ERROR);
    } catch (JsonException) {
        throw new FormaInvalida();
    }
    if ($valor instanceof stdClass && property_exists($valor, 'apagada')) {
        $c = campos($valor, ['version', 'apagada']);
        if ($c['version'] !== 1 || $c['apagada'] !== true) {
            throw new FormaInvalida();
        }
        return ['version' => 1, 'apagada' => true];
    }
    $c = campos($valor, ['version', 'generada', 'bar', 'familias']);
    if ($c['version'] !== 1) {
        throw new FormaInvalida();
    }
    return [
        'version' => 1,
        'generada' => entero($c['generada'], MAX_HORA),
        'bar' => unoDe($c['bar'], ESTADOS_BAR),
        'familias' => array_map('familia', lista($c['familias'], 0, MAX_FAMILIAS)),
    ];
}

/** Un fichero de esta carpeta que puede faltar o estar dañado, sin fiarse de lo que PHP recuerde de él. */
function leerSiSePuede(string $fichero): string
{
    clearstatcache(true, $fichero);
    return is_file($fichero) ? (string) @file_get_contents($fichero) : '';
}

/** El mayor de los números guardados que se pueda leer; 0 si ninguno. */
function leerUltimo(): int
{
    $guardada = json_decode(leerSiSePuede(FICHERO_CARTA), true, 16);
    $enCarta = is_array($guardada) ? ($guardada['numero'] ?? null) : null;
    // El salto de línea del final dice que el número está entero.
    $aparte = leerSiSePuede(FICHERO_NUMERO);
    return max(
        // Con más de 18 cifras no vale: ningún envío podría superarlo.
        is_int($enCarta) && $enCarta < 10 ** 18 ? $enCarta : 0,
        preg_match('/\A' . PATRON_NUMERO . '\n\z/', $aparte) === 1 ? (int) $aparte : 0,
    );
}

/** Escribe un fichero propio de esta petición y lo comprueba leyéndolo: solo se renombra lo que está entero. */
function prepararTemporal(string $contenido): string
{
    $ruta = TEMPORAL . bin2hex(random_bytes(16));
    $fichero = fopen($ruta, 'xb');
    register_shutdown_function(static function () use ($ruta): void {
        @unlink($ruta);
    });
    // fsync antes de renombrar: si se va la luz, queda lo anterior o lo nuevo, nunca algo a medias.
    $escrito = $fichero !== false
        && fwrite($fichero, $contenido) === strlen($contenido)
        && fflush($fichero)
        && fsync($fichero)
        && fclose($fichero)
        && chmod($ruta, 0644);
    if (!$escrito || file_get_contents($ruta) !== $contenido) {
        throw new RuntimeException('no se puede escribir en la carpeta');
    }
    return $ruta;
}

/** Fecha de un fichero o carpeta según el disco, o null si no está. */
function fecha(string $ruta): ?int
{
    clearstatcache(true, $ruta);
    $fecha = @filemtime($ruta);
    return $fecha === false ? null : $fecha;
}

/** Borra lo que dejaron peticiones que murieron a medias. $ahora es la hora del disco, que puede no ser la de PHP. */
function limpiarAbandonados(int $ahora): void
{
    foreach ([__DIR__ . '/.carta.tmp*', RELEVO . '*'] as $patron) {
        foreach (glob($patron) ?: [] as $ruta) {
            $fecha = fecha($ruta);
            if ($fecha !== null && $ahora - $fecha > ABANDONADO) {
                is_dir($ruta) ? @rmdir($ruta) : @unlink($ruta);
            }
        }
    }
}

/** Distingue un cerrojo de otro posterior en el mismo sitio. null si no hay ninguno. */
function idCerrojo(): ?string
{
    clearstatcache(true, CERROJO);
    $datos = @stat(CERROJO);
    return $datos === false ? null : $datos['ino'] . '-' . $datos['mtime'];
}

/**
 * Quita ese cerrojo y ningún otro. Lo llaman su dueño y quien lo encuentra viejo, y podrían coincidir: solo lo borra el
 * que consigue crear la carpeta de relevo de ese cerrojo, y después de ver que sigue siendo el mismo.
 */
function quitarCerrojo(string $id): void
{
    if (!@mkdir(RELEVO . $id)) {
        return;
    }
    if (idCerrojo() === $id) {
        @rmdir(CERROJO);
    }
    @rmdir(RELEVO . $id);
}

/** Coge el cerrojo y devuelve su identidad, o null si no lo consigue a tiempo. Se suelta solo al acabar la petición. */
function tomarCerrojo(int $ahora): ?string
{
    $inicio = hrtime(true);
    do {
        if (@mkdir(CERROJO)) {
            $id = idCerrojo();
            if ($id !== null) {
                // También se ejecuta tras un exit o un error.
                register_shutdown_function('quitarCerrojo', $id);
            }
            return $id;
        }
        $id = idCerrojo();
        $fecha = fecha(CERROJO);
        // En valor absoluto: una fecha futura, por un cambio de reloj, tampoco puede parar esto para siempre.
        if ($id !== null && $fecha !== null && abs($ahora - $fecha) > CERROJO_VIEJO) {
            quitarCerrojo($id);
        }
        usleep(random_int(20000, 60000));
    } while (hrtime(true) - $inicio < ESPERA_CERROJO_NS);
    return null;
}

/** La hora que llevará carta.json. La página mira Last-Modified, en segundos, y tiene que cambiar en cada envío. */
function horaSiguiente(): int
{
    $hora = time();
    $anterior = fecha(FICHERO_CARTA);
    return $anterior !== null && $anterior >= $hora && $anterior < $hora + 60 ? $anterior + 1 : $hora;
}

function recibir(): void
{
    if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST') {
        header('Allow: POST');
        responder(405, ['ok' => false]);
    }

    $cuerpo = leerCuerpo();
    if (strlen($cuerpo) > TAMANO_MAXIMO) {
        responder(413, ['ok' => false]);
    }

    $numero = (string) ($_SERVER['HTTP_X_CARTA_NUMERO'] ?? '');
    $firma = (string) ($_SERVER['HTTP_X_CARTA_FIRMA'] ?? '');
    $esperada = hash_hmac('sha256', $numero . "\n" . $cuerpo, leerClave());
    if (preg_match('/\A' . PATRON_NUMERO . '\z/', $numero) !== 1 || !hash_equals($esperada, $firma)) {
        responder(401, ['ok' => false]);
    }

    // JSON_HEX_TAG: en el fichero no hay ningún «<», por si alguien lo sirviera como HTML.
    $json = json_encode(
        validar($cuerpo) + ['numero' => (int) $numero],
        JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE | JSON_HEX_TAG,
    );
    $carta = prepararTemporal($json);
    $aparte = prepararTemporal($numero . "\n");
    $ahora = fecha($carta) ?? time();
    limpiarAbandonados($ahora);

    // Desde aquí, de uno en uno.
    $cerrojo = tomarCerrojo($ahora);
    if ($cerrojo === null) {
        responder(503, ['ok' => false]);
    }
    $ultimo = leerUltimo();
    if ((int) $numero <= $ultimo) {
        responder(409, ['ultimo' => $ultimo]);
    }
    if (!touch($carta, horaSiguiente())) {
        throw new RuntimeException('no se puede fechar la carta');
    }
    // Si esta petición se ha quedado parada más de un minuto, otra ha podido tomarle el cerrojo.
    if (idCerrojo() !== $cerrojo) {
        responder(503, ['ok' => false]);
    }
    // Primero el número: un corte entre los dos gasta el número, pero nunca deja pasar un repetido.
    if (!rename($aparte, FICHERO_NUMERO) || !rename($carta, FICHERO_CARTA)) {
        throw new RuntimeException('no se puede guardar la carta');
    }
    responder(200, ['ok' => true]);
}

try {
    recibir();
} catch (FormaInvalida) {
    responder(422, ['ok' => false]);
} catch (Throwable) {
    responder(500, ['ok' => false]);
}
