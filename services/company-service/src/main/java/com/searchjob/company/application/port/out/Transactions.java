package com.searchjob.company.application.port.out;

public interface Transactions {
    <T> T requiresNew(java.util.function.Supplier<T> work);
}
