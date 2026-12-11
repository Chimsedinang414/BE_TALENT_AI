package com.searchjob.application.cqrs;

import com.searchjob.application.infrastructure.messaging.InterviewCdcProjector;
import com.searchjob.application.infrastructure.search.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InterviewCdcProjectorTests {
    final ObjectMapper mapper = new ObjectMapper();
    final ElasticsearchProjectionClient elastic = mock(ElasticsearchProjectionClient.class);
    final InterviewSearch search = mock(InterviewSearch.class);
    final InterviewCdcProjector projector = new InterviewCdcProjector(mapper, elastic, search);
    @Test void deletesUseBeforeImageAndDurableLsnTombstones() {
        UUID id = UUID.randomUUID(); when(search.interviewIndex()).thenReturn("qa_interviews");
        projector.project(mapper.writeValueAsString(Map.of("payload", Map.of("op", "d",
                "source", Map.of("schema", "application", "table", "interviews", "lsn", 125), "before", Map.of("id", id)))));
        verify(search).initialize(); verify(elastic).index("qa_interviews", id, 125, Map.of("id", id, "deleted", true));
    }
    @Test void historyDeletesAreRoutedSeparately() {
        UUID id = UUID.randomUUID(); when(search.historyIndex()).thenReturn("qa_interview_history");
        projector.project(mapper.writeValueAsString(Map.of("op", "d", "source", Map.of("schema", "application", "table", "interview_history", "lsn", 126), "before", Map.of("id", id))));
        verify(elastic).index("qa_interview_history", id, 126, Map.of("id", id, "deleted", true));
    }
    @Test void poisonEventsFailBeforeIndexingInsteadOfCommittingIncompleteRows() {
        for (String table : List.of("applications", "interviews")) {
            assertThrows(RuntimeException.class, () -> projector.project(mapper.writeValueAsString(Map.of("op", "u",
                    "source", Map.of("schema", "application", "table", table, "lsn", 10),
                    "after", Map.of("id", UUID.randomUUID(), "document", "__debezium_unavailable_value")))));
        }
        assertThrows(IllegalArgumentException.class, () -> projector.project(mapper.writeValueAsString(Map.of("op", "d",
                "source", Map.of("schema", "application", "table", "interviews", "lsn", 0), "before", Map.of("id", UUID.randomUUID())))));
        verifyNoInteractions(elastic, search);
    }
    @Test void kafkaTombstoneIsIgnoredAfterDeleteEnvelope() { projector.project(null); verifyNoInteractions(elastic, search); }
}
