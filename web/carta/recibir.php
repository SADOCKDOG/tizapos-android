<?php

declare(strict_types=1);

/*
 * Recibe la carta que envía la caja y la deja en carta.json, que es lo que lee la página.
 *
 * POST con el JSON de CartaPublica (CartaPublica.kt) y dos cabeceras:
 *   X-Carta-Numero  entero positivo de hasta 18 cifras, mayor que el del último envío aceptado
 *   X-Carta-Firma   hex(HMAC-SHA256(clave, numero + "\n" + cuerpo)), en minúsculas
 *
 * 200 aceptada · 401 firma o cabeceras · 405 método · 409 número atrasado · 413 tamaño · 422 forma · 500 interno.
 *
 * El 500 no dice la causa ni la apunta: en un hosting compartido el registro de errores puede quedar dentro de esta
 * misma carpeta. Las causas posibles son que falte clave.php o no tenga una clave válida, que no se pueda escribir en
 * la carpeta, o que alguien haya tocado carta.json a mano. En ese último caso, basta con borrarla.
 */

error_reporting(E_ALL & ~E_DEPRECATED & ~E_USER_DEPRECATED);
ini_set('display_errors', '0');
ini_set('log_errors', '0');

const TAMANO_MAXIMO = 256 * 1024;
const FICHERO_CARTA = __DIR__ . '/carta.json';
const FICHERO_TEMPORAL = __DIR__ . '/.carta.tmp';
const FICHERO_CERROJO = __DIR__ . '/.carta.lock';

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
    if (!is_string($clave) || preg_match('/\A[A-HJ-NP-Z2-9]{28}\z/', $clave) !== 1) {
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

/** El número del último envío aceptado, que va dentro de carta.json. Si no se entiende, falla: un 0 dejaría repetir. */
function leerUltimo(): int
{
    if (!file_exists(FICHERO_CARTA)) {
        return 0;
    }
    $guardada = json_decode((string) file_get_contents(FICHERO_CARTA), true, 16, JSON_THROW_ON_ERROR);
    if (!is_array($guardada) || !is_int($guardada['numero'] ?? null)) {
        throw new RuntimeException('carta.json no lleva su número');
    }
    return $guardada['numero'];
}

/** Sustituye carta.json de una vez. Se llama con el cerrojo cogido, así que el temporal es de uno solo. */
function guardar(array $carta, int $numero): void
{
    // JSON_HEX_TAG: en el fichero no hay ningún «<», por si alguien lo sirviera como HTML.
    $json = json_encode($carta + ['numero' => $numero], JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE | JSON_HEX_TAG);

    // La página mira Last-Modified, que va en segundos: dos envíos en el mismo segundo no pueden llevar la misma hora.
    $hora = time();
    if (file_exists(FICHERO_CARTA)) {
        $anterior = (int) filemtime(FICHERO_CARTA);
        if ($anterior >= $hora && $anterior < $hora + 60) {
            $hora = $anterior + 1;
        }
    }

    $temporal = fopen(FICHERO_TEMPORAL, 'wb');
    // fsync antes de renombrar: si se va la luz, queda la carta anterior o la nueva, nunca una a medias.
    $escrito = $temporal !== false
        && fwrite($temporal, $json) === strlen($json)
        && fflush($temporal)
        && fsync($temporal)
        && fclose($temporal);
    if (!$escrito
        || !chmod(FICHERO_TEMPORAL, 0644)
        || !touch(FICHERO_TEMPORAL, $hora)
        || !rename(FICHERO_TEMPORAL, FICHERO_CARTA)
    ) {
        throw new RuntimeException('no se puede guardar la carta');
    }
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
    if (preg_match('/\A[1-9][0-9]{0,17}\z/', $numero) !== 1 || !hash_equals($esperada, $firma)) {
        responder(401, ['ok' => false]);
    }

    $carta = validar($cuerpo);

    // Desde aquí, de uno en uno: el cerrojo se suelta solo al acabar la petición.
    $cerrojo = fopen(FICHERO_CERROJO, 'cb');
    if ($cerrojo === false || !flock($cerrojo, LOCK_EX)) {
        throw new RuntimeException('no se puede coger el cerrojo');
    }
    $ultimo = leerUltimo();
    if ((int) $numero <= $ultimo) {
        responder(409, ['ultimo' => $ultimo]);
    }
    guardar($carta, (int) $numero);
    responder(200, ['ok' => true]);
}

try {
    recibir();
} catch (FormaInvalida) {
    responder(422, ['ok' => false]);
} catch (Throwable) {
    responder(500, ['ok' => false]);
}
