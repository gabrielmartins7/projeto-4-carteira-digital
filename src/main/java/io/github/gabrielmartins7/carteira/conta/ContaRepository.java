package io.github.gabrielmartins7.carteira.conta;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ContaRepository extends JpaRepository<ContaDomain, Long> {

	/** Só para CONSULTAR. Não tranca nada, então não use para alterar o saldo. O Spring Data lê o nome do método e monta: {@code SELECT ... FROM conta WHERE usuario_id = ?}. */
	Optional<ContaDomain> findByUsuarioId(Long usuarioId);

	/**
	 * Lê as contas e as TRANCA até o fim da transação. Use sempre que for alterar o saldo.
	 *
	 * <p>{@code PESSIMISTIC_WRITE} acrescenta {@code FOR NO KEY UPDATE} ao SELECT: é o FOR UPDATE de quem não vai mudar a chave da linha. Outra transação que
	 * peça a mesma conta por aqui espera a primeira terminar, e só então lê, já com o saldo novo. Quem só
	 * consulta não espera.
	 *
	 * <p><b>{@code ORDER BY} evita deadlock.</b> O banco tranca as linhas na ordem em que as lê. Exemplo sem
	 * ordem: Ana paga Beto enquanto Beto paga Ana.
	 * <pre>
	 * pedido 1: tranca Ana,  e quer Beto  (que está com o pedido 2)
	 * pedido 2: tranca Beto, e quer Ana   (que está com o pedido 1)   um espera o outro para sempre
	 * </pre>
	 * Com todos trancando do menor id para o maior, o pedido 2 espera logo na primeira conta, sem segurar nada.
	 *
	 * <p><b>Cuidado:</b> não leia a mesma conta sem trava antes, na mesma transação. O Hibernate guarda na
	 * memória o objeto da primeira leitura e devolveria aquele, com o saldo velho.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT c FROM ContaDomain c WHERE c.usuarioId IN :usuarios ORDER BY c.usuarioId")
	List<ContaDomain> trancar(Collection<Long> usuarios);

}
