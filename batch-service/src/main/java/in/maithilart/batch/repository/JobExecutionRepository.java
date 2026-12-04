package in.maithilart.batch.repository;

import in.maithilart.batch.constant.ExecutionStatus;
import in.maithilart.batch.entity.JobExecutionRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface JobExecutionRepository extends JpaRepository<JobExecutionRecord, Long>, JpaSpecificationExecutor<JobExecutionRecord> {

    Optional<JobExecutionRecord> findByExecutionId(String executionId);

    Optional<JobExecutionRecord> findFirstByJobDefinitionIdAndStatusOrderByCreatedAtDesc(Long jobDefinitionId, ExecutionStatus status);

    Optional<JobExecutionRecord> findFirstByJobDefinitionIdOrderByCreatedAtDesc(Long jobDefinitionId);

    List<JobExecutionRecord> findByStatus(ExecutionStatus status);

    List<JobExecutionRecord> findByJobDefinitionIdInAndStatus(Collection<Long> jobDefinitionIds, ExecutionStatus status);

    Page<JobExecutionRecord> findByJobDefinitionIdOrderByCreatedAtDesc(Long jobDefinitionId, Pageable pageable);

    Page<JobExecutionRecord> findByStatusOrderByCreatedAtDesc(ExecutionStatus status, Pageable pageable);

    Page<JobExecutionRecord> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
