package com.fdrledger.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "deadline_alerts")
public class DeadlineAlertEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "instrument_id", nullable = false)
    private Long instrumentId;

    @Column(name = "rule_code", nullable = false, length = 64)
    private String ruleCode;

    @Column(name = "attested_maturity_date", nullable = false)
    private LocalDate attestedMaturityDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getInstrumentId() { return instrumentId; }
    public void setInstrumentId(Long instrumentId) { this.instrumentId = instrumentId; }
    public String getRuleCode() { return ruleCode; }
    public void setRuleCode(String ruleCode) { this.ruleCode = ruleCode; }
    public LocalDate getAttestedMaturityDate() { return attestedMaturityDate; }
    public void setAttestedMaturityDate(LocalDate attestedMaturityDate) { this.attestedMaturityDate = attestedMaturityDate; }
    public Instant getCreatedAt() { return createdAt; }
}
