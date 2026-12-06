package in.aditya.project.traffix.analytics.repository;

import in.aditya.project.traffix.analytics.model.RequestEventDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface RequestEventRepository extends MongoRepository<RequestEventDocument, String> {
}
