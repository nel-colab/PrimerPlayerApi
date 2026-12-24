# Concursos

Se vende un sticker físico y cada unidad pagada dentro del plazo incluye un boleto. Al preparar el concurso se elige la
animación (`PATOS`, `MAZMORRA`, `KARTS` o `TORRE`): queda fija al publicar y solo cambia el dibujo y los textos. El
ganador no lo elige la tienda ni la animación: sale de una regla fija y de un número que publica la red
[drand](https://drand.love) después de cerrada la lista.

## Regla (`primer-player-concurso/1`)

```
lista    = "boleto;participante" por línea, en orden de boleto, unidas por \n
huella   = SHA-256(lista)
puntaje  = HMAC-SHA256(clave = número público, mensaje = concurso|huella|boleto)
```

Gana el puntaje más bajo. Los siguientes son los demás ganadores y hasta 10 suplentes; cada participante ocupa un solo
lugar. No existen porcentajes ni pesos en la base, el código ni el panel.

## Etapas

| Estado | Qué ocurre | Quién |
|---|---|---|
| `BORRADOR` | Se edita libremente | ADMIN |
| `PUBLICADO` | Reglas, bases, ronda y huella quedan fijas. Se emiten y anulan boletos cada 20 s | ADMIN publica; el resto, el sistema |
| `CERRADO` | 5 min después del cierre se congela la lista. Una devolución ya no cambia nada | Sistema |
| `SORTEADO` | Se descarga la ronda, se valida su firma BLS y se guarda el resultado | Sistema |
| `CANCELADO` | Solo si no hay ningún boleto | ADMIN |

- Si drand no responde, se espera la **misma** ronda.
- Si el servidor estuvo caído y la lista se cierra tarde, se usa la primera ronda posterior a 30 minutos: una que todavía
  no existe al cerrar.
- Las compras de cuentas del personal no dan boletos.

## Qué impide manipularlo

- La migración `V32` rechaza en la base (triggers) cambiar reglas publicadas, editar o borrar boletos y resultados, o
  cerrar con una huella que no corresponda.
- Cada movimiento de boletos lleva la huella del anterior, y esa huella va en el correo de cada comprador.
- La API no tiene endpoints para sortear, cerrar ni agregar boletos (`niElAdminPuedeSortearNiTocarUnConcursoPublicado`).

**Límite:** quien controle por completo el servidor podría desactivar los triggers, pero el cambio se notaría al comparar
con las huellas ya enviadas. Lo que la matemática no detecta son compras falsas *antes* del cierre: se controla con la
boleta de cada venta y el conteo público por origen (web o tienda).

## Comprobar un concurso

En la página del concurso, «Comprobar en mi navegador». O sin usar la web de la tienda (Node.js 20 o superior):

```bash
node verificador-concursos.mjs https://la-tienda PPC-2026-001
```

## Pruebas

`SorteoTest` (vectores RFC 4231, resultado calculado con otro programa, uniformidad por chi-cuadrado), `DrandTest`
(rondas reales y firmas alteradas) y `ConcursosIntegracionTest` (manipulación, roles, concurrencia, 10.000 boletos).
Versión larga de la uniformidad:

```bash
./mvnw -Dtest=SorteoTest -Dconcursos.sorteos=1000000 test
```

## Antes de publicar el primero

Abogado y contador deben revisar la mecánica y las bases. La edad y el parentesco no se validan automáticamente: se
revisan al entregar el premio. El precio del producto se puede cambiar en el catálogo aunque el concurso esté abierto;
no hay que hacerlo, porque las bases prometen el mismo precio.
