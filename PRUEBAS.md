# Verificación de Air Hockey 2.0.1

- Java 25 y Paper 26.2 build 135.
- Las seis clases Java recompiladas coinciden byte por byte con las del JAR
  distribuido. El contenido de `plugin.yml` coincide al normalizar espacios
  y saltos de línea.
- Pasaron 15 pruebas de JUnit, incluidas las de goles, saque, límites de
  paletas, recuperación del disco y separación entre mesas.
- El JAR distribuido arrancó en Paper sin clientes conectados.

**Artefacto:** `AirHockey-Paper-26.2-2.0.1.jar`  
**SHA-256:** `2daef562e56642f65415230f4c14ff10e156b2de5d0483890355a55631726a9a`

## Prueba multijugador pendiente para esta versión

1. Coloca una mesa en un mundo de pruebas. Entra con dos jugadores y prueba
   una partida a siete goles y una revancha. Confirma que el marcador se
   reinicie y que el control responda desde ambos puestos.
2. Haz que un jugador se aleje de su puesto o se desconecte. Comprueba que
   la partida termine y que los puestos se puedan volver a ocupar.
3. Si hay cuatro jugadores, coloca una segunda mesa. Juega en ambas y comprueba
   que los goles y las paletas de una no afecten a la otra.
4. Reinicia el servidor y comprueba que las mesas reaparezcan sin duplicarse.
