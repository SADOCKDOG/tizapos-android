# UI/UX y layout

Un TPV no es una aplicación de oficina. La usa alguien **de pie, durante horas,
con las manos ocupadas y a veces con ruido de fondo**. Eso cambia los criterios.

## Pantallas

| Pantalla | Para qué | Densidad |
|---|---|---|
| **Venta** | La principal. Carta, carrito, total | Máxima. Es donde se pasa el día |
| **Inventario** | Stock, productos, reposición | Media |
| **Caja** | Turno, arqueo, descuadre | Baja. Se usa dos veces al día |
| **Escáner** | Cámara a pantalla completa | Nula. Solo la vista previa |
| **Configuración** | Hardware, impresión, sincronización | Baja |

## Layout de la pantalla de venta

Es la pantalla que decide si el sistema sirve. Tres zonas:

```
┌─────────────────────────────────────────────────────────────┐
│  Barra superior: turno abierto · hora · red · impresora  ⚙  │  ← estado siempre visible
├──────────────────────────────┬──────────────────────────────┤
│                              │                              │
│   CARTA                      │        CARRITO               │
│   (categorías + productos)   │        (líneas)               │
│                              │                              │
│   Objetivos de 64 dp         │   ┌────────────────────────┐ │
│   Un toque = añadir          │   │ 2 × Cerveza    4,50 €  │ │
│                              │   │ 1 × Café       1,15 €  │ │
│                              │   └────────────────────────┘ │
│                              │                              │
│                              ├─────────────────────────────┤
│                              │  TOTAL          12,40 €     │  ← grande, siempre visible
│                              │  IVA incluido   2,15 €     │
│                              │  [        COBRAR        ]   │  ← el botón más grande
└──────────────────────────────┴──────────────────────────────┘
```

**Decisiones que no son obvias:**

- **El total y el botón COBRAR están siempre visibles.** No se desplazan con el
  carrito. Si hay que bajar para ver el total, el camarero duda.
- **Carta a la izquierda, carrito a la derecha.** Donde cae el ojo primero es
  donde se elige el producto; el carrito se consulta, no se busca.
- **Un toque añade el producto.** Sin diálogo de confirmación en el camino crítico.
- **El estado del hardware siempre visible.** Si la impresora no responde, hay que
  saberlo *antes* de cobrar, no al imprimir.

## Criterios concretos

| Requisito | Criterio |
|---|---|
| Objetivos táctiles | Mínimo 48 dp; productos de venta, 64 dp o más |
| TalkBack | Etiqueta en todos los elementos |
| Contraste | 4,5:1 texto normal, 3:1 texto grande |
| Color | Nunca la única señal: icono **más** texto |
| Tamaño de texto | Escalado del sistema hasta 200 % sin cortar precios |
| Foco | Orden lógico; los diálogos atrapan el foco y lo devuelven |
| Formato | Castellano; `dd/MM/aaaa`, `1.234,56 €` |

## El criterio que más se olvida

**Cobrar debe poder hacerse entero con TalkBack activo.**

No es una casualidad: la misma interfaz que se usa rápido con las manos ocupadas
es la que necesita leerse bien cuando hay prisa y luz de sol.

## Diseño para el ruido y la luz

Los estados de error se comunican con **icono y sonido**, no solo con color. Una
pantalla junto a una cafetera a pleno sol no se lee bien.

El sonido de escaneo es **configurable**: en un local ruidoso molesta.

## Escáner

- Antirrebote de 1,5 s por código: evita añadir 5 cervezas de un barrido accidental.
- Modo escaneo continuo para producto suelto.
- Feedback sonoro y háptico por escaneo, configurable.

## Formato de importes

Formato español siempre: `1.234,56 €` — punto de millares, coma decimal,
símbolo del euro detrás. El signo menos va delante en los negativos: `-12,00 €`.

Ver [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §14.