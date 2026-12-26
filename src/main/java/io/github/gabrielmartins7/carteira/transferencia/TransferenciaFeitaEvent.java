package io.github.gabrielmartins7.carteira.transferencia;

/**
 * Um EVENTO: "isto aconteceu". Quem transfere só anuncia; quem se interessa escuta. Assim, a transferência nem
 * sabe que existe notificação, e um novo interessado não exige mexer nela.
 */
public record TransferenciaFeitaEvent(Long transferenciaId) {
}
