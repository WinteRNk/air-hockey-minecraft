# Air Hockey

**Versión:** 2.0.1 · **Servidor:** Paper 26.2 (build 135) · **Java:** 25

Air hockey para dos jugadores dentro de Minecraft. Coloca una mesa, ocupa una
portería y mueve la paleta con la mirada. Gana quien llega a siete goles.

Puedes instalar varias mesas en el mismo servidor. No necesitas mods ni un
paquete de recursos en el cliente. Este proyecto de Winter’s Lab está hecho
para Paper; no se ha verificado en Folia.

## Instalar

1. Detén el servidor.
2. Coloca `AirHockey-Paper-26.2-2.0.1.jar` en `plugins/`. Si ya tenías el plugin de Paper, retira su JAR anterior.
3. Inicia Paper y comprueba que AirHockey se habilite en la consola.

## Colocar mesas

Con permisos de operador o `airhockey.admin`, ponte en el futuro puesto rojo sobre un piso firme y plano. Mira hacia la zona despejada y ejecuta `/airhockey crear pista-1`. La mesa aparecerá delante de ti y se alineará con un eje cardinal. Reserva aproximadamente 11 × 6 bloques por mesa, dos bloques de altura libre y espacio para caminar alrededor. Para poner dos en paralelo, empieza con seis bloques entre los centros.

| Comando | Uso |
| --- | --- |
| `/airhockey crear <nombre>` | Coloca y guarda una mesa. |
| `/airhockey lista` | Muestra las mesas guardadas. |
| `/airhockey eliminar <nombre>` | Retira la mesa y libera sus puestos. |
| `/airhockey salir` | Salida opcional de la mesa actual. |
| `/airhockey ayuda` | Muestra las instrucciones. |

La ubicación se guarda en `plugins/AirHockey/config.yml`. Las mesas reaparecen cuando sus chunks están cargados. Las partidas en curso empiezan de cero tras un reinicio.

## Jugar

Cada jugador se para en una marca de color y hace **clic derecho en la portería de ese extremo**. Con los dos puestos ocupados, hay una cuenta regresiva de tres segundos. Mira hacia la superficie para mover la paleta en tu mitad. Para salir, aléjate de tu marca. Al terminar o cancelarse la partida, la mesa queda disponible para volver a entrar con un clic.

## Qué cambió en 2.0.1

El disco va un poco más lento, las paletas ya no llegan hasta la línea frente a
la portería y la mesa tiene luces en los bordes. El marcador y la victoria a
siete goles siguen igual.

## Compilar

Con JDK 25 y Maven 3.9, ejecuta `mvn clean verify`. Maven genera `target/AirHockey-Paper-26.2-2.0.1.jar`. La API de Paper es una dependencia de compilación y el JAR no incorpora librerías externas. Consulta [PRUEBAS.md](PRUEBAS.md) para ver el estado de la verificación.

