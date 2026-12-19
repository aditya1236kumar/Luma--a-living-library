package com.luma.documents;

import com.luma.common.EntityStore;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EmbeddingModelRepository extends EntityStore<EmbeddingModel> {
    Optional<EmbeddingModel> findByModelKey(String modelKey);

    @Modifying
    @Query(value = """
            INSERT INTO embedding_models (model_key, dimensions) VALUES (:key, :dimensions)
            ON CONFLICT (model_key) DO NOTHING
            """, nativeQuery = true)
    void register(String key, int dimensions);
}
