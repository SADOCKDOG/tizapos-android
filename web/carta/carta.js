// La carta al día: pinta lo que la caja deja en carta.json sobre la carta de reserva que ya lleva la página.
// generar.py mete este fichero dentro de index.html. Si algo falla aquí, la carta de reserva sigue a la vista.
(() => {
'use strict';
const CADA = 30000, CADA_MAXIMO = 300000, PLAZO = 15000, CADUCA = 15 * 60000;
const COLUMNAS = ['Tapa', 'Plato', 'Ración'];
const SIN_ROTULO = ['Unidad', 'Plato'];
const BAR = ['ABIERTO', 'SIN_COCINA', 'CERRADO'];
const ESTADOS = {DISPONIBLE: '', AGOTADO: 'Agotado hoy', SIN_COCINA: 'Cocina cerrada', NO_AHORA: 'Ahora no'};

const uno = s => document.querySelector(s), todos = s => [...document.querySelectorAll(s)];
const nav = uno('nav'), apartados = uno('.apartados'), voz = uno('[role=status]'), boton = uno('.ver-ale'), fecha = uno('.fecha');
const reserva = {nav: nav.cloneNode(true), apartados: apartados.cloneNode(true)};
const fechaDeReserva = fecha.textContent;
const deReserva = nombre => [...reserva.apartados.children].find(s => s.dataset.familia === nombre);

/* ---- Construir. Los datos entran solo como texto o atributo, nunca como HTML. ---- */

function el(etiqueta, clase, ...hijos) {
  const e = document.createElement(etiqueta);
  if (clase) e.className = clase;
  e.append(...hijos.filter(Boolean));
  return e;
}
const importe = c => (c / 100).toFixed(2).replace('.', ',').replace(/\B(?=(\d{3})+,)/g, '.');
const euros = c => importe(c) + ' €';
const rotulo = f => SIN_ROTULO.includes(f.nombre) ? '' : f.nombre;

function nombreYDetalle(p, etiqueta, estado) {
  const e = el(etiqueta, etiqueta === 'th' ? '' : 'pl', p.nombre, p.descripcion && el('span', 'det', p.descripcion),
    estado && el('span', 'est', estado),
    el('span', 'ale', !p.alergenos ? 'Alérgenos: Consúltanos'
      : p.alergenos.length ? 'Alérgenos: ' + p.alergenos.join(', ') : 'Sin alérgenos declarados'));
  if (etiqueta === 'th') e.scope = 'row';
  return e;
}

function tabla(productos, titulo, estado) {
  const cols = COLUMNAS.filter(c => productos.some(p => p.formatos.some(f => f.nombre === c)));
  const cabeza = el('tr', '', el('th', '', el('span', 'vh', 'Plato')), ...cols.map(c => el('th', '', c)));
  [...cabeza.children].forEach(th => { th.scope = 'col'; });
  const filas = productos.map(p => {
    const agotado = estado(p) === ESTADOS.AGOTADO;
    const fila = el('tr', estado(p) && 'nd', nombreYDetalle(p, 'th', agotado ? '' : estado(p)));
    if (agotado) {
      const td = el('td', 'est', estado(p));
      td.colSpan = cols.length;
      fila.append(td);
    } else {
      cols.forEach(c => {
        const f = p.formatos.find(x => x.nombre === c);
        fila.append(f ? el('td', '', importe(f.centimos)) : el('td', 'no', el('span', 'vh', 'No hay')));
      });
    }
    return fila;
  });
  return el('table', '', el('caption', 'vh', titulo + ', precios en euros'), el('thead', '', cabeza), el('tbody', '', ...filas));
}

function precios(p) {
  if (p.formatos.length === 1 && !rotulo(p.formatos[0])) return el('span', 'pr', euros(p.formatos[0].centimos));
  return el('span', 'pr fos', ...p.formatos.map(f => el('span', '', el('span', 'fo', f.nombre), ' ', el('span', 'im', euros(f.centimos)))));
}

function lista(productos, precioComun, estado) {
  return el('ul', 'lista' + (precioComun && productos.length > 4 ? ' dos' : ''), ...productos.map(p =>
    el('li', estado(p) && 'nd', nombreYDetalle(p, 'span', estado(p)), !precioComun && precios(p))));
}

/** El precio va en el título si hay varios productos, con un solo formato, el mismo y de nombre corto, y al mismo precio. */
function comun(productos) {
  const f = productos[0].formatos[0];
  return productos.length > 1 && f.nombre.length <= 20 && productos.every(p => p.formatos.length === 1 && p.formatos[0].nombre === f.nombre
    && p.formatos[0].centimos === f.centimos) ? (rotulo(f) + ' ' + euros(f.centimos)).trim() : '';
}

const enColumnas = productos => productos.some(p => p.formatos.length > 1) && productos.every(p =>
  p.formatos.every((f, i) => COLUMNAS.includes(f.nombre) && p.formatos.findIndex(x => x.nombre === f.nombre) === i));

const aId = nombre => nombre.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase()
  .replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'apartado';

function apartado(f, usados, estado) {
  const fija = f.fueraDeCarta ? null : deReserva(f.nombre);
  const titulo = f.fueraDeCarta ? 'Sugerencias del día' : fija ? fija.querySelector('h2').textContent : f.nombre;
  const base = f.fueraDeCarta ? 'sugerencias' : fija ? fija.id : aId(f.nombre);
  // Reservado aunque hoy no haya: así el id de una familia que se llamase igual no cambia de un día a otro.
  if (!f.fueraDeCarta) usados.add('sugerencias');
  const conNotas = fija && !usados.has(base);
  let id = base;
  for (let n = 2; usados.has(id); n++) id = base + '-' + n;
  usados.add(id);

  const precio = comun(f.productos), h2 = el('h2', '', titulo);
  const nota = donde => { const n = conNotas && fija.querySelector(donde); return n && n.cloneNode(true); };
  const seccion = el('section', '',
    el('header', '', f.fueraDeCarta ? el('div', '', h2, el('p', 'sub', 'Fuera de carta')) : h2, precio && el('p', 'todo', precio)),
    nota('.nota:not(.fin)'),
    enColumnas(f.productos) ? tabla(f.productos, titulo, estado) : lista(f.productos, precio, estado),
    nota('.nota.fin'));
  seccion.id = id;
  seccion.tabIndex = -1;
  if (!f.fueraDeCarta) seccion.dataset.familia = f.nombre;

  const deMenu = fija && [...reserva.nav.children].find(a => a.getAttribute('href') === '#' + fija.id);
  const enlace = el('a', '', f.fueraDeCarta ? 'Sugerencias' : deMenu ? deMenu.textContent : f.nombre);
  enlace.setAttribute('href', '#' + id);
  return {seccion, enlace};
}

/* ---- Cambiar solo lo que cambia: quien lee no pierde el sitio ni el foco. ---- */

/** Lo que identifica a cada hijo entre una carta y la siguiente; los repetidos se numeran. */
function claves(padre) {
  const vistos = new Map(), res = new Map();
  for (const n of padre.childNodes) {
    if (n.nodeType !== 1) continue;
    const texto = /^(LI|TR)$/.test(n.nodeName) && n.firstChild && n.firstChild.firstChild;
    const clave = n.nodeName + (n.id || n.getAttribute('href') || (texto && texto.data) || (n.nodeName === 'SPAN' && n.className) || '');
    const veces = (vistos.get(clave) || 0) + 1;
    vistos.set(clave, veces);
    res.set(n, clave + '\n' + veces);
  }
  return res;
}

function igualar(viejo, nuevo, soloHijos) {
  if (viejo.nodeType !== 1) {
    if (viejo.data !== nuevo.data) viejo.data = nuevo.data;
    return;
  }
  if (!soloHijos) {
    if (viejo.isEqualNode(nuevo)) return;
    for (const a of [...viejo.attributes]) if (!nuevo.hasAttribute(a.name)) viejo.removeAttribute(a.name);
    for (const a of [...nuevo.attributes]) if (viejo.getAttribute(a.name) !== a.value) viejo.setAttribute(a.name, a.value);
  }
  const nuevas = claves(nuevo), quedan = new Set(nuevas.values()), porClave = new Map();
  for (const [n, c] of claves(viejo)) if (quedan.has(c)) porClave.set(c, n); else n.remove();
  let sitio = viejo.firstChild;
  for (const n of [...nuevo.childNodes]) {
    const par = n.nodeType === 1 ? porClave.get(nuevas.get(n)) : sitio && sitio.nodeType === n.nodeType ? sitio : null;
    if (!par) {
      viejo.insertBefore(n, sitio);
      continue;
    }
    if (par === sitio) sitio = sitio.nextSibling; else viejo.insertBefore(par, sitio);
    igualar(par, n);
  }
  while (sitio) {
    const sobra = sitio;
    sitio = sitio.nextSibling;
    sobra.remove();
  }
}

/** Hace [cambio] sin que se mueva lo que hay a la vista. El navegador no lo hace solo en todas partes (Safari). */
function sinMoverse(cambio) {
  const foco = document.activeElement, borde = nav.getBoundingClientRect().bottom;
  const testigos = scrollY > 0 ? todos('.apartados li,.apartados tr,.apartados header,.aviso').map(e => [e, e.getBoundingClientRect()])
    .filter(([, r]) => r.bottom > borde).map(([e, r]) => [e, r.top]) : [];
  const marcado = nav.querySelector('[aria-current]'), x = marcado && marcado.offsetLeft - nav.scrollLeft;
  cambio();
  const testigo = testigos.find(([e]) => e.isConnected);
  if (testigo) {
    const salto = testigo[0].getBoundingClientRect().top - testigo[1];
    if (salto) scrollBy(0, salto);
  }
  if (marcado && marcado.isConnected && scrollY > 0) nav.scrollLeft = marcado.offsetLeft - x;
  if (foco && foco !== document.body && document.activeElement !== foco) {
    (foco.isConnected && !foco.hidden ? foco : nav.querySelector('a')).focus({preventScroll: true});
  }
}

/* ---- El menú señala el apartado que se está leyendo. ---- */

let actual = '';
function marcar(id) {
  actual = id;
  for (const a of nav.children) {
    const si = a.getAttribute('href') === '#' + id;
    if (si) a.setAttribute('aria-current', 'true'); else a.removeAttribute('aria-current');
    if (si) nav.scrollTo({left: a.offsetLeft - nav.clientWidth / 2 + a.clientWidth / 2});
  }
}
function mirar() {
  const ss = [...apartados.children];
  if (!ss.length) return;
  let s = ss[0];
  if (innerHeight + scrollY >= document.documentElement.scrollHeight - 4) s = ss[ss.length - 1];
  else for (const x of ss) if (x.getBoundingClientRect().top < innerHeight * .3) s = x;
  if (s.id !== actual) marcar(s.id);
}
addEventListener('scroll', mirar, {passive: true});
addEventListener('resize', mirar);
nav.addEventListener('click', e => {
  const a = e.target.closest('a');
  if (a) marcar(a.getAttribute('href').slice(1));
});
boton.addEventListener('click', () => {
  boton.setAttribute('aria-pressed', String(document.body.classList.toggle('con-ale')));
});

/* ---- Pintar lo que se sabe en este momento. ---- */

/** La última carta buena, o null para la de reserva. `edad` en ms al recibirla; null si no se sabe. */
let carta = null, edad = null, desde = null, pintada = '', barDicho = null, relojCaduca;

/** Con los dos relojes: performance.now puede pararse con el móvil dormido, y la hora puede cambiarla el dueño del móvil. */
const pasado = () => Math.max(0, performance.now() - desde.p, Date.now() - desde.d);

/** Cuándo la mandó la caja, con la hora del bar y no la del móvil. */
function actualizada(generada) {
  if (!Number.isInteger(generada)) return '';
  const d = new Date(generada), zona = {timeZone: 'Europe/Madrid'};
  return 'Carta actualizada el ' + d.toLocaleDateString('es-ES', {day: '2-digit', month: '2-digit', year: 'numeric', ...zona})
    + ' a las ' + d.toLocaleTimeString('es-ES', {hour: '2-digit', minute: '2-digit', hourCycle: 'h23', ...zona});
}

/** Pueden haber cambiado desde entonces: sin una carta reciente no se afirma ninguno, ni que no lleve. */
const sinAlergenos = f => ({...f, productos: f.productos.map(p => ({...p, alergenos: null}))});

const mostrar = (e, si) => { if (e.hidden === si) e.hidden = !si; };

function pintar() {
  const ahora = carta && edad !== null ? edad + pasado() : Infinity, fresca = ahora <= CADUCA;
  clearTimeout(relojCaduca);
  if (fresca) relojCaduca = setTimeout(pintar, CADUCA - ahora + 1000);

  const bar = fresca ? carta.bar : null, conEstados = fresca && bar !== 'CERRADO';
  const familias = !carta ? [] : carta.familias.filter(f => f.productos.length && (conEstados || !f.fueraDeCarta));
  familias.sort((a, b) => b.fueraDeCarta - a.fueraDeCarta);
  const viva = familias.length > 0, cuando = viva ? actualizada(carta.generada) : fechaDeReserva;
  // Aparte de lo demás: la caja confirma la carta cada 5 minutos, y entonces solo cambia la hora.
  if (fecha.textContent !== cuando) sinMoverse(() => { fecha.textContent = cuando; mostrar(fecha, !!cuando); });
  const firma = !carta ? '' : JSON.stringify([fresca, bar, carta.familias]);
  if (firma === pintada) return;
  pintada = firma;

  let menu = reserva.nav.cloneNode(true), cuerpo = reserva.apartados.cloneNode(true);
  if (viva) {
    const usados = new Set(), partes = familias.map(f => apartado(fresca ? f : sinAlergenos(f), usados, p => conEstados ? ESTADOS[p.estado] : ''));
    menu = el('nav', '', ...partes.map(p => p.enlace));
    cuerpo = el('div', '', ...partes.map(p => p.seccion));
  }
  for (const a of menu.children) if (a.getAttribute('href') === '#' + actual) a.setAttribute('aria-current', 'true');

  sinMoverse(() => {
    todos('.bar').forEach(e => mostrar(e, e.dataset.bar === bar));
    mostrar(boton, viva);
    igualar(nav, menu, true);
    igualar(apartados, cuerpo, true);
  });
  mirar();

  if (bar) {
    // Solo los cambios: al abrir la página el aviso ya se lee en su sitio.
    if (barDicho && barDicho !== bar) {
      voz.textContent = bar === 'ABIERTO' ? (barDicho === 'CERRADO' ? 'Ya estamos abiertos.' : 'La cocina ya está abierta.')
        : uno('.bar[data-bar=' + bar + '] strong').textContent;
    }
    barDicho = bar;
  } else {
    // Ya no se sabe: lo último que se dijo no puede seguir ahí para quien llegue después con un lector de pantalla.
    voz.textContent = '';
  }
}

/* ---- Leer carta.json. ---- */

const esTexto = t => typeof t === 'string';
const esCarta = c => !!c && c.version === 1 && !c.apagada && BAR.includes(c.bar) && Array.isArray(c.familias)
  && c.familias.every(f => f && esTexto(f.nombre) && typeof f.fueraDeCarta === 'boolean' && Array.isArray(f.productos)
    && f.productos.every(p => p && esTexto(p.nombre) && esTexto(p.descripcion)
      && Object.prototype.hasOwnProperty.call(ESTADOS, p.estado)
      && (p.alergenos === null || Array.isArray(p.alergenos) && p.alergenos.every(esTexto))
      && Array.isArray(p.formatos) && p.formatos.length > 0
      && p.formatos.every(x => x && esTexto(x.nombre) && Number.isInteger(x.centimos))));

function leida(texto) {
  try {
    const c = JSON.parse(texto);
    return esCarta(c) ? c : null;
  } catch (e) {
    return null;
  }
}

let leyendo = false, fallos = 0, modificada = null, ultima = -Infinity, otraVez = false, relojLeer;

/** [salida] son los dos relojes al preguntar, no al recibir: si el móvil se duerme con la lectura a medias, ese rato cuenta. */
function fechar(respuesta, salida) {
  const servidor = Date.parse(respuesta.headers.get('Date')), cambio = Date.parse(modificada);
  edad = isNaN(servidor) || isNaN(cambio) ? null : Math.max(0, servidor - cambio);
  desde = salida;
}

async function leer() {
  if (leyendo || document.visibilityState !== 'visible') return;
  leyendo = true;
  const salida = {p: performance.now(), d: Date.now()};
  ultima = salida.p;
  const corte = new AbortController(), plazo = setTimeout(() => corte.abort(), PLAZO);
  let bien = false;
  try {
    // Sin la caché del navegador: así un 304 llega aquí tal cual, con su Date, y Last-Modified se recuerda aunque no venga.
    const r = await fetch('carta.json', {
      cache: 'no-store', signal: corte.signal, headers: modificada ? {'If-Modified-Since': modificada} : {},
    });
    if (r.status === 304 && modificada) {
      modificada = r.headers.get('Last-Modified') || modificada;
      fechar(r, salida);
      bien = true;
    } else if (r.status === 200) {
      const texto = await r.text();
      carta = leida(texto);
      modificada = r.headers.get('Last-Modified');
      fechar(r, salida);
      bien = true;
    } else if (r.status === 404 || r.status === 410) {
      carta = modificada = null;
    }
  } catch (e) {
    // Sin conexión: vale la última carta mientras no caduque.
  }
  clearTimeout(plazo);
  leyendo = false;
  fallos = bien ? 0 : fallos + 1;
  programar(otraVez ? 5000 : Math.min(CADA * 2 ** fallos, CADA_MAXIMO));
  otraVez = false;
  pintar();
}

function programar(espera) {
  clearTimeout(relojLeer);
  if (document.visibilityState === 'visible') relojLeer = setTimeout(leer, espera);
}

/** Al volver a la página o a tener conexión: primero se quita lo caducado y luego se pregunta, sin repetir muy seguido. */
function volver() {
  clearTimeout(relojLeer);
  if (document.visibilityState !== 'visible') return;
  pintar();
  // La lectura a medias puede ser de antes de dormirse: al acabar, otra enseguida.
  if (leyendo) otraVez = true;
  else programar(Math.max(0, ultima + 5000 - performance.now()));
}
document.addEventListener('visibilitychange', volver);
addEventListener('pageshow', e => { if (e.persisted) volver(); });
addEventListener('online', volver);

mirar();
leer();
})();
