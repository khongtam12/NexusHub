//package iuh.fit.knowledgeservice.service.media;
//
//import iuh.fit.knowledgeservice.client.StorageServiceClient;
//import iuh.fit.knowledgeservice.model.ContentMedia;
//import iuh.fit.knowledgeservice.model.MediaAsset;
//import iuh.fit.knowledgeservice.model.KnowledgeContent;
//import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
//import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
//import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
//import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.Test;
//import org.junit.jupiter.api.extension.ExtendWith;
//import org.mockito.Mock;
//import org.mockito.junit.jupiter.MockitoExtension;
//
//import java.util.List;
//import java.util.Optional;
//
//import static org.mockito.ArgumentMatchers.any;
//import static org.mockito.ArgumentMatchers.anyString;
//import static org.mockito.Mockito.never;
//import static org.mockito.Mockito.times;
//import static org.mockito.Mockito.verify;
//import static org.mockito.Mockito.when;
//
//@ExtendWith(MockitoExtension.class)
//class MediaLifecycleTest {
//
//    @Mock
//    private MediaAssetRepository assetRepository;
//    @Mock
//    private ContentMediaRepository contentMediaRepository;
//    @Mock
//    private KnowledgeContentRepository contentRepository;
//    @Mock
//    private SafeHttpFetcher fetcher;
//    @Mock
//    private MediaUploader uploader;
//    @Mock
//    private StorageServiceClient storageServiceClient;
//
//    private MediaMirrorService service;
//
//    @BeforeEach
//    void setUp() {
//        MediaLimits limits = new MediaLimits(5L * 1024 * 1024, 30, 100, List.of("image/png"));
//        service = new MediaMirrorService(assetRepository, contentMediaRepository, contentRepository, limits, fetcher, uploader,
//                storageServiceClient);
//    }
//
//    @Test
//    void twoContentsShareOneAsset_deletingFirstDoesNotDeleteS3File() {
////        when(contentMediaRepository.findByContentId("content-1"))
////                .thenReturn(List.of(ContentMedia.builder().content(KnowledgeContent.builder().id("content-1").build()).assetId("asset-1").build()));
////        when(contentMediaRepository.countByAssetId("asset-1")).thenReturn(1L);
//
//        service.unlinkContentMedia("content-1");
//
//        verify(contentMediaRepository).deleteByContentId("content-1");
//        verify(storageServiceClient, never()).deleteFile(anyString());
//        verify(assetRepository, never()).delete(any());
//    }
//
//    @Test
//    void lastContentReferencingAsset_deletingItDeletesS3FileAndAssetRow() {
//        when(contentMediaRepository.findByContentId("content-2"))
//                .thenReturn(List.of(ContentMedia.builder().content(KnowledgeContent.builder().id("content-2").build()).assetId("asset-1").build()));
//        when(contentMediaRepository.countByAssetId("asset-1")).thenReturn(0L);
//        MediaAsset asset = MediaAsset.builder().id("asset-1").s3Key("knowledge/t1/abc.png").build();
//        when(assetRepository.findById("asset-1")).thenReturn(Optional.of(asset));
//
//        service.unlinkContentMedia("content-2");
//
//        verify(contentMediaRepository).deleteByContentId("content-2");
//        verify(storageServiceClient).deleteFile("knowledge/t1/abc.png");
//        verify(assetRepository).delete(asset);
//    }
//
//    @Test
//    void contentWithNoMedia_isNoOp() {
//        when(contentMediaRepository.findByContentId("content-3")).thenReturn(List.of());
//
//        service.unlinkContentMedia("content-3");
//
//        verify(contentMediaRepository, never()).deleteByContentId(anyString());
//        verify(storageServiceClient, never()).deleteFile(anyString());
//    }
//
//    @Test
//    void contentWithTwoAssets_onlyDeletesTheOneWithNoRemainingRefs() {
//        when(contentMediaRepository.findByContentId("content-4")).thenReturn(List.of(
//                ContentMedia.builder().content(KnowledgeContent.builder().id("content-4").build()).assetId("asset-shared").build(),
//                ContentMedia.builder().content(KnowledgeContent.builder().id("content-4").build()).assetId("asset-orphaned").build()));
//        when(contentMediaRepository.countByAssetId("asset-shared")).thenReturn(1L);
//        when(contentMediaRepository.countByAssetId("asset-orphaned")).thenReturn(0L);
//        MediaAsset orphaned = MediaAsset.builder().id("asset-orphaned").s3Key("knowledge/t1/orphan.png").build();
//        when(assetRepository.findById("asset-orphaned")).thenReturn(Optional.of(orphaned));
//
//        service.unlinkContentMedia("content-4");
//
//        verify(assetRepository, never()).findById("asset-shared");
//        verify(storageServiceClient, times(1)).deleteFile(anyString());
//        verify(storageServiceClient).deleteFile("knowledge/t1/orphan.png");
//    }
//}
