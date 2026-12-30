package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.exam.ExamPart;
import com.smsweb.sms.repositories.exam.ExamPartRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ExamPartService {
    private final ExamPartRepository repository;

    public ExamPartService(ExamPartRepository repository) {
        this.repository = repository;
    }

    public List<ExamPart> getAll() {
        return repository.findAllByOrderBySortOrderAscPartNameAsc();
    }

    public ExamPart get(Long id) {
        return repository.findById(id).orElseThrow(() -> new IllegalArgumentException("Paper type not found."));
    }

    /** Creates a paper type when id is null, otherwise updates it. */
    public ExamPart save(Long id, String name, String shortLabel, String localName,
                         int sortOrder) {
        ExamPart part = id == null ? new ExamPart() : get(id);
        part.setPartName(ExamText.required(name, "Paper type name", 50));
        part.setShortLabel(ExamText.optional(shortLabel, "Short label", 20));
        part.setLocalName(ExamText.optional(localName, "Local name", 100));
        part.setSortOrder(sortOrder);
        part.setActive(true); // no status on screen, so a saved row is always usable
        return repository.save(part);
    }

    public void delete(Long id) {
        repository.deleteById(id);
    }
}
