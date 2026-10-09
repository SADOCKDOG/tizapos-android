# UI/UX y layout

Un TPV no es una aplicación de oficina. La usa alguien **de pie, durante horas,
con las manos ocupadas y a veces con ruido de fondo**. En hostelería, además, el
camarero lo usa **andando y con una mano**, junto a la mesa. Eso cambia los
criterios.

## Pantallas

### TPV Core (tablet de barra)

| Pantalla | Para qué | Densidad |
|---|---|---|
| **Sala** | Mapa de mesas por zona, con su estado | Media. Es la pantalla de inicio |
| **Cuenta** | Las líneas de una mesa o de un pedido de barra, añadir, marchar, precuenta | Máxima |
| **Cobro** | Efectivo, tarjeta, mixto, dividir la cuenta | Baja, botones grandes |
| **Caja** | Turno, arqueo, descuadre | Baja. Se usa dos veces al día |
| **Inventario** | Existencias, mermas, recuentos | Media |
| **Gestión** | Carta, mesas, pases, puestos, impresoras, empleados, dispositivos, pagos | Baja. Solo el gerente |

### Comandera (móvil del camarero)

| Pantalla | Para qué | Densidad |
|---|---|---|
| **Sala** | Mesas de su zona, con su estado | Media |
| **Comanda** | Carta por categorías, comensales, pase de cada línea, notas, enviar | Máxima |
| **Mesa** | Lo pedido por pases, qué está marchado, marchar el siguiente pase | Media |

La comandera **no cobra**: cobrar es en barra.

## Sala

```
┌────────────────────────────────────────────────────────────┐
│  [ Interior ]  [ Terraza ]           Ana · 21:34 · Core OK │
├────────────────────────────────────────────────────────────┤
│   ┌────────┐  ┌────────┐  ┌────────┐  ┌────────┐           │
│   │   T1   │  │   T2   │  │   T3   │  │   T4   │           │
│   │ libre  │  │  4 p.  │  │  2 p.  │  │  PRE-  │           │
│   │        │  │2.º esp.│  │ 1.º ✓  │  │ CUENTA │           │
│   └────────┘  └────────┘  └────────┘  └────────┘           │
│                                                            │
│                                     [ + Pedido de barra ]  │
└────────────────────────────────────────────────────────────┘
```

Cada mesa muestra, de un vistazo: **libre u ocupada, comensales, pase en curso y
si hay un pase esperando**. El estado se ve con **texto e icono**, no solo con
color.

## Comanda en la comandera

```
┌──────────────────────────────┐
│ T2 · 4 comensales      Enviar│  ← siempre visible
├──────────────────────────────┤
│ Bebidas  Primeros  Segundos  │  ← categorías
├──────────────────────────────┤
│  Cerveza      Tinto verano   │
│  Agua         Refresco       │  ← un toque añade
├──────────────────────────────┤
│ Pase: [Bebida] [1.º] [2.º]   │  ← pase de lo que se añade
│ 2 × Cerveza          Bebida  │
│ 1 × Salmorejo        1.º     │
│ 1 × Secreto  "poco hecho" 2.º│
└──────────────────────────────┘
```

**Decisiones que no son obvias:**

- **El botón Enviar está siempre visible** y dice cuántas líneas van a salir.
- **El pase por defecto viene del producto** (la bebida va con las bebidas, el
  secreto con los segundos), pero se puede cambiar con un toque.
- **Enviar no es lo mismo que marchar.** Según la configuración de pases, unos
  salen a cocina al enviar y otros esperan a que el camarero los marche.
- **Una comanda no se da por enviada hasta que el Core la confirma.** Si no hay
  red, la pantalla lo dice claramente y reintenta sola.

## Cuenta en el Core

```
┌─────────────────────────────────────────────────────────────┐
│  T2 · Interior · 4 comensales · abierta 21:02 · Ana         │
├──────────────────────────────┬──────────────────────────────┤
│   CARTA                      │  BEBIDAS              ✓ 21:03│
│   (categorías + productos)   │   2 × Cerveza       4,50 €   │
│                              │  PRIMEROS             ✓ 21:05│
│   Objetivos de 64 dp         │   1 × Salmorejo     6,00 €   │
│   Un toque = añadir          │  SEGUNDOS           en espera │
│                              │   1 × Secreto      14,00 €   │
│                              ├──────────────────────────────┤
│                              │  TOTAL             24,50 €   │
│                              │ [Marchar 2.º] [Precuenta]    │
│                              │ [         COBRAR          ]  │
└──────────────────────────────┴──────────────────────────────┘
```

- **El total y COBRAR están siempre visibles.** No se desplazan con las líneas.
- **Las líneas se agrupan por pase**, con su estado: marchado (y a qué hora) o en
  espera.
- **Una línea marchada no se borra:** se anula con motivo, y la anulación se
  imprime en su puesto.

## Barra de estado

En todas las pantallas del Core: **turno, empleado, red, impresoras (barra y
cocina), datáfono y nube**. En la comandera: **empleado y conexión con el Core**.
Si la impresora de cocina no responde, hay que saberlo *antes* de enviar la
comanda, no cuando el cliente pregunta por su plato.

## Criterios concretos

| Requisito | Criterio |
|---|---|
| Objetivos táctiles | Mínimo 48 dp; productos y mesas, 64 dp o más |
| Uso con una mano (comandera) | Acciones principales en la mitad inferior de la pantalla |
| TalkBack | Etiqueta en todos los elementos |
| Contraste | 4,5:1 texto normal, 3:1 texto grande |
| Color | Nunca la única señal: icono **más** texto |
| Tamaño de texto | Escalado del sistema hasta 200 % sin cortar precios |
| Foco | Orden lógico; los diálogos atrapan el foco y lo devuelven |
| Formato | Castellano; `dd/MM/aaaa`, `1.234,56 €` |

## El criterio que más se olvida

**Cobrar debe poder hacerse entero con TalkBack activo.**

La misma interfaz que se usa rápido con las manos ocupadas es la que necesita
leerse bien cuando hay prisa y luz de sol.

## Diseño para el ruido y la luz

Los estados de error se comunican con **icono, sonido y vibración**, no solo con
color. Una terraza a pleno sol no deja leer bien una pantalla.

## Identificación del empleado

Al empezar el turno, el empleado introduce su **PIN** en el dispositivo. El PIN
se vuelve a pedir tras un tiempo sin uso configurable, y para las acciones
sensibles (anular una línea marchada, invitar, abrir el cajón sin venta) según el
rol.

## Formato de importes

Formato español siempre: `1.234,56 €` — punto de millares, coma decimal,
símbolo del euro detrás. El signo menos va delante en los negativos: `-12,00 €`.

Ver [Funciones](funciones.md) y [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §14.
