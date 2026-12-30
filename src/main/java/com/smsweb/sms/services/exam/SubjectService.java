package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.exam.ResultType;
import com.smsweb.sms.models.exam.Subject;
import com.smsweb.sms.repositories.exam.SubjectRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SubjectService {
    private final SubjectRepository repository;

    public SubjectService(SubjectRepository repository) {
        this.repository = repository;
    }

    public List<Subject> getAll() {
        return repository.findAllByOrderBySortOrderAscSubjectNameAsc();
    }

    public Subject get(Long id) {
        return repository.findById(id).orElseThrow(() -> new IllegalArgumentException("Subject not found."));
    }

    /** Creates a subject when id is null, otherwise updates it. */
    public Subject save(Long id, String name, String shortName, String localName,
                        ResultType resultType, int sortOrder) {
        Subject subject = id == null ? new Subject() : get(id);
        subject.setSubjectName(ExamText.required(name, "Subject name", 100));
        subject.setShortName(ExamText.optional(shortName, "Short name", 20));
        subject.setLocalName(ExamText.optional(localName, "Local name", 100));
        if (resultType == null) {
            throw new IllegalArgumentException("Choose Marks or Grade.");
        }
        subject.setResultType(resultType);
        subject.setSortOrder(sortOrder);
        subject.setActive(true); // no status on screen, so a saved row is always usable
        return repository.save(subject);
    }

    public void delete(Long id) {
        repository.deleteById(id);
    }
}
