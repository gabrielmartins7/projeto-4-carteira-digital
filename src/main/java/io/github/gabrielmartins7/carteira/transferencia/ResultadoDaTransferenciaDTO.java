package io.github.gabrielmartins7.carteira.transferencia;

/**
 * @param comprovante o da transferência feita agora ou, numa repetição, o da original
 * @param repetida true se a chave já tinha sido usada e nenhum dinheiro foi movido agora
 */
public record ResultadoDaTransferenciaDTO(ComprovanteDTO comprovante, boolean repetida) {
}
