package co.gymplatform.gymmanagement.application;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.domain.Branch;
import co.gymplatform.gymmanagement.domain.BranchStatus;
import co.gymplatform.gymmanagement.infrastructure.BranchRepository;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Consultas de sedes. Aqui viven las reglas de negocio de lectura
 * (por ejemplo: el publico solo ve sedes activas), no en el controlador.
 */
@Service
public class BranchQueryService {

	private final BranchRepository branchRepository;

	public BranchQueryService(BranchRepository branchRepository) {
		this.branchRepository = branchRepository;
	}

	/** Sedes visibles para cualquier persona: solo las activas, por nombre. */
	@Transactional(readOnly = true)
	public List<Branch> listActiveBranches() {
		return branchRepository.findAllByStatusOrderByNameAsc(BranchStatus.ACTIVE);
	}

	/**
	 * Una sede activa por su slug. Si no existe o esta inactiva se responde
	 * igual (404): el publico no debe poder distinguir ambos casos.
	 */
	@Transactional(readOnly = true)
	public Branch getActiveBranchBySlug(String slug) {
		return branchRepository.findBySlugAndStatus(slug, BranchStatus.ACTIVE)
				.orElseThrow(() -> new ResourceNotFoundException(
						"BRANCH_NOT_FOUND",
						"Sede no encontrada",
						"No existe una sede activa con ese identificador."));
	}

	/**
	 * Resumen de varias sedes, para otros modulos (por ejemplo, las sedes
	 * de un plan). Las que no existen simplemente no aparecen.
	 */
	@Transactional(readOnly = true)
	public List<BranchSummary> summariesOf(Collection<UUID> branchIds) {
		return branchRepository.findAllById(branchIds).stream()
				.map(b -> new BranchSummary(b.getId(), b.getName(), b.getSlug(), b.getStatus() == BranchStatus.ACTIVE))
				.sorted((a, b) -> a.name().compareToIgnoreCase(b.name()))
				.toList();
	}

	/** Datos minimos de una sede para otros modulos (sin entidades JPA). */
	public record BranchSummary(UUID id, String name, String slug, boolean active) {
	}

}
