package com.searchjob.application.application.port.out;

import com.searchjob.application.domain.*;
import com.searchjob.application.application.model.*;
import com.searchjob.application.application.model.Responses.*;
import java.util.*;
import java.util.function.Supplier;

public interface UnitOfWork {
    <T> T execute(Supplier<T> operation);
    /** Register callbacks inside an active unit of work; a successful commit invokes neither. */
    void afterCompletion(Runnable rollback, Runnable unknown);
}
