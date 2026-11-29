package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import java.util.*;

public interface SkillRepository {
    Optional<Skill> findById(Long id);
    List<Skill> findAllById(Iterable<Long> ids);
    boolean existsBySkillNameIgnoreCase(String name);
    boolean existsBySkillNameIgnoreCaseAndSkillIdNot(String name, Long id);
    PageResponse<Skill> search(String keyword, int page, int size);
    Skill saveAndFlush(Skill skill);
    void delete(Skill skill);
    void flush();
}
