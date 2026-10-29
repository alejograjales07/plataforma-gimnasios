package co.gymplatform.gymmanagement.application;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.domain.Branch;
import co.gymplatform.gymmanagement.domain.BranchStatus;
import co.gymplatform.gymmanagement.infrastructure.BranchRepository;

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

}
