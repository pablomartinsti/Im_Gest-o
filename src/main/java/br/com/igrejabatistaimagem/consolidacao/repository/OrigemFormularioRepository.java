package br.com.igrejabatistaimagem.consolidacao.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import br.com.igrejabatistaimagem.consolidacao.entity.OrigemFormulario;
import br.com.igrejabatistaimagem.consolidacao.enums.TipoOrigemFormulario;

public interface OrigemFormularioRepository extends JpaRepository<OrigemFormulario, UUID> {

    List<OrigemFormulario> findAllByOrderByOrdemAscNomeAsc();

    @Query("""
            select new br.com.igrejabatistaimagem.consolidacao.dto.response.OrigemFormularioResponse(
                o.id, o.nome, o.tipo, o.ativa)
            from OrigemFormulario o where o.tipo = :tipo order by o.ordem, o.nome, o.id
            """)
    List<br.com.igrejabatistaimagem.consolidacao.dto.response.OrigemFormularioResponse> listarCandidatosImportacao(
            @org.springframework.data.repository.query.Param("tipo") TipoOrigemFormulario tipo);

    List<OrigemFormulario> findAllByAtivaTrueOrderByOrdemAscNomeAsc();
    List<OrigemFormulario> findAllByTipoAndAtivaTrueOrderByOrdemAscNomeAsc(TipoOrigemFormulario tipo);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_READ)
    @Query("select o from OrigemFormulario o where o.id = :id")
    java.util.Optional<OrigemFormulario> buscarParaUso(@org.springframework.data.repository.query.Param("id") UUID id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrigemFormulario o where o.id = :id")
    java.util.Optional<OrigemFormulario> buscarParaAlteracao(@org.springframework.data.repository.query.Param("id") UUID id);

    @Query("select coalesce(max(origem.ordem), 0) from OrigemFormulario origem")
    int buscarMaiorOrdem();
}
