package com.searchjob.application.usecase.boundary;

/** The use case calls this boundary after completing its work. Implemented by presenters. */
@FunctionalInterface
public interface OutputBoundary<T, R> {
    R present(T output);
}
