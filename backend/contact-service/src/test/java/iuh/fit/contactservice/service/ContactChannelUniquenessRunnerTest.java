package iuh.fit.contactservice.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ContactChannelUniquenessRunnerTest {

    @Mock
    private EntityManager entityManager;
    @Mock
    private TransactionTemplate transactionTemplate;
    @Mock
    private Query duplicateQuery;
    @Mock
    private Query createIndexQuery;

    @InjectMocks
    private ContactChannelUniquenessRunner runner;

    @BeforeEach
    void setUp() {
        when(entityManager.createNativeQuery(startsWith("SELECT tenant_id"))).thenReturn(duplicateQuery);
        when(duplicateQuery.setMaxResults(anyInt())).thenReturn(duplicateQuery);
        when(entityManager.createNativeQuery(startsWith("CREATE UNIQUE INDEX"))).thenReturn(createIndexQuery);
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    @Test
    void conDinhDanhTrungGiuaHaiContact_thiKhongTaoIndex() {
        when(duplicateQuery.getResultList()).thenReturn(List.<Object[]>of(new Object[] {"tenant-1", "TELEGRAM", "555", 2L}));

        assertThat(runner.createUniqueIndexIfNoDuplicates()).isFalse();

        verify(createIndexQuery, never()).executeUpdate();
    }

    @Test
    void khongConTrung_thiTaoIndex() {
        when(duplicateQuery.getResultList()).thenReturn(List.of());

        assertThat(runner.createUniqueIndexIfNoDuplicates()).isTrue();

        verify(createIndexQuery).executeUpdate();
    }
}
