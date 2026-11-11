package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionMediaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.stream.StreamSupport;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContentVersionMediaServiceTest {

    @Mock
    private ContentMediaRepository contentMediaRepository;
    @Mock
    private KnowledgeContentVersionMediaRepository versionMediaRepository;

    private ContentVersionMediaService service;

    @BeforeEach
    void setUp() {
        service = new ContentVersionMediaService(contentMediaRepository, versionMediaRepository);
    }

    @Test
    void replaceSnapshotFlushesDeleteBeforeReinsertingTheSameAsset() {
        KnowledgeContentVersion version = KnowledgeContentVersion.builder().id("version-1").build();
        MediaAsset asset = MediaAsset.builder().id("asset-1").build();
        ContentMedia first = ContentMedia.builder().asset(asset).displayOrder(1).build();
        ContentMedia duplicate = ContentMedia.builder().asset(asset).displayOrder(2).build();
        when(contentMediaRepository.findByContentIdOrderByDisplayOrderAsc("content-1"))
                .thenReturn(List.of(first, duplicate));

        service.replaceSnapshot(version, "content-1");

        InOrder writes = inOrder(versionMediaRepository);
        writes.verify(versionMediaRepository).deleteByVersionId("version-1");
        writes.verify(versionMediaRepository).flush();
        writes.verify(versionMediaRepository).saveAll(argThat(rows ->
                StreamSupport.stream(rows.spliterator(), false).count() == 1));
    }

    @Test
    void replaceSnapshotLeavesAnEmptyVersionWithoutMediaRows() {
        KnowledgeContentVersion version = KnowledgeContentVersion.builder().id("version-1").build();
        when(contentMediaRepository.findByContentIdOrderByDisplayOrderAsc("content-1"))
                .thenReturn(List.of());

        service.replaceSnapshot(version, "content-1");

        verify(versionMediaRepository).deleteByVersionId("version-1");
        verify(versionMediaRepository).flush();
        verify(versionMediaRepository, never()).saveAll(argThat(rows -> true));
    }
}
