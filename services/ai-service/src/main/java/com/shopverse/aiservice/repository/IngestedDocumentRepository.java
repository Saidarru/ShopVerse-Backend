package com.shopverse.aiservice.repository;

import com.shopverse.aiservice.model.DocumentSource;
import com.shopverse.aiservice.model.DocumentStatus;
import com.shopverse.aiservice.model.IngestedDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface IngestedDocumentRepository extends JpaRepository<IngestedDocument, UUID> {

    Optional<IngestedDocument> findByDocumentSourceAndSourceIdentifier(
            DocumentSource documentSource,
            String sourceIdentifier
    );

    List<IngestedDocument> findByDocumentSource(DocumentSource documentSource);

    List<IngestedDocument> findByStatus(DocumentStatus status);

    boolean existsByDocumentSourceAndSourceIdentifier(
            DocumentSource documentSource,
            String sourceIdentifier
    );
}
