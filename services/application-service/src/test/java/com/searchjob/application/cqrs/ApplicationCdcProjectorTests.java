package com.searchjob.application.cqrs;

import com.searchjob.application.infrastructure.messaging.ApplicationCdcProjector;
import com.searchjob.application.infrastructure.search.ElasticsearchProjectionClient;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApplicationCdcProjectorTests {
    final ObjectMapper mapper = new ObjectMapper();
    final ElasticsearchProjectionClient elastic = mock(ElasticsearchProjectionClient.class);
    final ApplicationCdcProjector projector = new ApplicationCdcProjector(mapper, elastic);
    final UUID id = UUID.randomUUID();

    ApplicationCdcProjectorTests() { when(elastic.applications()).thenReturn("applications"); when(elastic.history()).thenReturn("history"); }

    Map<String, Object> row() {
        var row = new LinkedHashMap<String, Object>();
        row.put("id", id.toString());
        for (String key : List.of("job_id","company_id","applicant_id","resume_id")) row.put(key, UUID.randomUUID().toString());
        row.put("resume_object_key","private/key.pdf"); row.put("resume_file_name","cv.pdf");
        row.put("resume_content_type","application/pdf"); row.put("resume_size_bytes",42); row.put("resume_version",2);
        row.put("version",3); row.put("status","reviewing"); row.put("created_at","2026-11-28T00:00:00Z");
        row.put("updated_at","2026-11-28T00:00:01Z"); row.put("job_snapshot","{\"title\":\"Java Developer\"}");
        row.put("applicant_snapshot","{\"fullName\":\"Candidate\",\"certificates\":[]}"); row.put("cover_letter",null);
        return row;
    }
    String event(String operation, String table, Object row, long lsn) {
        return mapper.writeValueAsString(Map.of("op",operation,"source",Map.of("schema","application","table",table,"lsn",lsn),
                operation.equals("d") ? "before" : "after",row));
    }
    @Test void snapshotsAndUpdatesCreateCompleteDocumentsWithPrivateReferenceAndBusinessVersion() {
        for (String operation : List.of("r","c","u")) projector.project(event(operation,"applications",row(),123));
        var document = ArgumentCaptor.forClass(Map.class);
        verify(elastic,times(3)).index(eq("applications"),eq(id),eq(123L),document.capture());
        var value = document.getValue();
        assertEquals(3L,value.get("version")); assertEquals("reviewing",value.get("status"));
        assertEquals(Map.of("title","Java Developer"),value.get("jobSnapshot"));
        assertEquals("private/key.pdf",value.get("resumeObjectKey")); assertEquals(false,value.get("deleted"));
    }
    @Test void physicalDeleteCreatesDurableMarkerEvenWhenBeforeContainsOnlyPrimaryKey() {
        projector.project(event("d","applications",Map.of("id",id.toString()),200));
        verify(elastic).index("applications",id,200L,Map.of("id",id.toString(),"cdcLsn",200L,"deleted",true));
    }
    @Test void historyKeepsNullPreviousStatusAndNote() {
        var row = new LinkedHashMap<String,Object>(); row.put("id",id.toString());
        row.put("application_id",UUID.randomUUID().toString()); row.put("new_status","submitted");
        row.put("changed_by",UUID.randomUUID().toString()); row.put("created_at","2026-11-28T00:00:00Z");
        row.put("application_version",0);
        projector.project(event("c","status_history",row,201));
        var document = ArgumentCaptor.forClass(Map.class);
        verify(elastic).index(eq("history"),eq(id),eq(201L),document.capture());
        assertTrue(document.getValue().containsKey("previousStatus")); assertNull(document.getValue().get("previousStatus"));
    }
    @Test void unavailableToastValueIsRejectedBeforeIndexing() {
        var row = row(); row.put("applicant_snapshot","__debezium_unavailable_value");
        assertThrows(RuntimeException.class,()->projector.project(event("u","applications",row,202)));
        verify(elastic,never()).index(any(),any(),anyLong(),any());
    }
    @Test void schemaEnvelopeIsSupportedAndKafkaTombstonesAreIgnored() {
        projector.project(null);
        var envelope = Map.of("payload",mapper.readTree(event("r","applications",row(),203)),"schema",Map.of());
        projector.project(mapper.writeValueAsString(envelope));
        verify(elastic).index(eq("applications"),eq(id),eq(203L),any());
    }
    @Test void unknownTableTruncateAndMissingPositionCannotSilentlyLoseData() {
        assertThrows(IllegalArgumentException.class,()->projector.project(event("c","outbox",row(),204)));
        assertThrows(IllegalArgumentException.class,()->projector.project(event("t","applications",row(),204)));
        assertThrows(IllegalArgumentException.class,()->projector.project(event("c","applications",row(),0)));
        verify(elastic,never()).index(any(),any(),anyLong(),any());
    }
}
