package com.fdrledger.persistence.entity;

import com.fdrledger.domain.model.ExtractionStatus;
import com.fdrledger.domain.model.LifecycleState;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "fdr_instruments")
public class FdrInstrumentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "institution_id", nullable = false, length = 64)
    private String institutionId;

    @Column(name = "institution_pk_id", nullable = false)
    private Long institutionPkId;

    @Column(name = "fdr_ref_no", nullable = false, length = 128)
    private String fdrRefNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_state", nullable = false, length = 32)
    private LifecycleState lifecycleState;

    @Enumerated(EnumType.STRING)
    @Column(name = "extraction_status", nullable = false, length = 32)
    private ExtractionStatus extractionStatus = ExtractionStatus.NONE;

    @Column(name = "document_storage_key", length = 128)
    private String documentStorageKey;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getInstitutionId() { return institutionId; }
    public void setInstitutionId(String institutionId) { this.institutionId = institutionId; }
    public Long getInstitutionPkId() { return institutionPkId; }
    public void setInstitutionPkId(Long institutionPkId) { this.institutionPkId = institutionPkId; }
    public String getFdrRefNo() { return fdrRefNo; }
    public void setFdrRefNo(String fdrRefNo) { this.fdrRefNo = fdrRefNo; }
    public LifecycleState getLifecycleState() { return lifecycleState; }
    public void setLifecycleState(LifecycleState lifecycleState) { this.lifecycleState = lifecycleState; }
    public ExtractionStatus getExtractionStatus() { return extractionStatus; }
    public void setExtractionStatus(ExtractionStatus extractionStatus) { this.extractionStatus = extractionStatus; }
    public String getDocumentStorageKey() { return documentStorageKey; }
    public void setDocumentStorageKey(String documentStorageKey) { this.documentStorageKey = documentStorageKey; }
    public Long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
