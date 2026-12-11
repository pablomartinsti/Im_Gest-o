package br.com.igrejabatistaimagem.consolidacao.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import br.com.igrejabatistaimagem.consolidacao.entity.TentativaPrimeiroDisparo;

public interface TentativaPrimeiroDisparoRepository extends JpaRepository<TentativaPrimeiroDisparo, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TentativaPrimeiroDisparo t where t.reservaId = :reservaId")
    Optional<TentativaPrimeiroDisparo> buscarPorReservaParaAtualizar(@Param("reservaId") UUID reservaId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TentativaPrimeiroDisparo t where t.metaMessageId = :metaMessageId")
    Optional<TentativaPrimeiroDisparo> buscarPorMensagemParaAtualizar(@Param("metaMessageId") String metaMessageId);

    List<TentativaPrimeiroDisparo> findAllByContatoIdOrderByIniciadoEmAsc(UUID contatoId);

    boolean existsByContatoId(UUID contatoId);

    boolean existsByContatoIdAndStatusIn(UUID contatoId, List<br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio> statuses);
}
