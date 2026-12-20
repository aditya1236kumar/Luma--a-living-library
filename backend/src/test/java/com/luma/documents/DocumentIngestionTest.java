package com.luma.documents;

import com.luma.DatabaseTestSupport;
import com.luma.auth.AccountProblem;
import com.luma.users.User;
import com.luma.users.UserRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;
import static com.luma.documents.Document.RightsBasis.OWNED;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentIngestionTest extends DatabaseTestSupport {
    @Autowired UserRepository users;
    @Autowired JdbcTemplate sql;
    @Autowired TransactionTemplate tx;
    @Autowired DocumentService service;
    @Autowired DocumentPipeline pipeline;
    @Autowired DocumentSettings settings;
    @Autowired PdfReader pdf;
    @Autowired EmbeddingService embeddings;
    @Autowired jakarta.persistence.EntityManager entityManager;
    UUID owner;
    UUID other;

    private UUID user() {
        return users.save(new User(UUID.randomUUID()+"@example.invalid","Reader",null)).getId();
    }

    @BeforeEach
    void readers() {
        owner = user();
        other = user();
    }

    @AfterEach
    void cleanup() {
        sql.update("DELETE FROM users WHERE id IN (?,?)",owner,other);
        for (int i=0;i<6;i++) pipeline.cleanup();
    }

    private MockMultipartFile txt(String name, String body) {
        return new MockMultipartFile("file",name,"text/plain",body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private DocumentService.View upload(String text) {
        return service.upload(owner,txt("notes.txt",text),OWNED,"Research");
    }

    private String key(UUID id) {
        return sql.queryForObject("SELECT storage_key FROM documents WHERE id=?",String.class,id);
    }

    @Test
    void perReaderQueueCapacityReleasesOnProcessing() {
        for (int i=0; i<8; i++) upload("Pending fixture "+i);
        assertThatThrownBy(() -> upload("More work")).hasMessageContaining("pending documents");
        pipeline.processNext();
        assertThat(upload("More work").status()).isEqualTo("PENDING");
    }

    @Test
    void validationRejectsMismatchesUnsafeNamesInvalidTextAndOversize() {
        for (var file : List.of(txt("../x.txt","hello"),txt("x.txt",""),txt("x.txt","a\0b"),
                txt("x.pdf","not a PDF"),txt("x.txt","%PDF-1.7"),txt("x.exe","text"),
                new MockMultipartFile("file","x.txt","text/plain",new byte[]{(byte)0xff}),
                new MockMultipartFile("file","x.pdf","application/pdf","fake".getBytes()))) {
            assertThatThrownBy(() -> UploadValidation.validate(file,100)).isInstanceOf(AccountProblem.class);
        }
        assertThatThrownBy(() -> UploadValidation.validate(txt("x.txt","12345"),4))
                .isInstanceOf(AccountProblem.class);
    }

    @Test
    void splitsByCodePointAndPreservesSourcePages() {
        var parts = TextChunks.split(List.of("A😀BCD","","next"),3,1);
        assertThat(parts).extracting(TextChunks.Chunk::content).containsExactly("A😀B","BCD","nex","xt");
        assertThat(parts).extracting(TextChunks.Chunk::page).containsExactly(1,1,3,3);
        assertThatThrownBy(() -> TextChunks.split(List.of("bad"),5,5)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void validatesDuplicatesOwnershipAndDurableRemovalIncludingVectors() {
        String text = "  My\r\npassage  ";
        var pending = upload(text);
        UUID id = pending.id();
        String key = key(id);
        assertThat(key).doesNotContain("notes");
        assertThat(settings.directory().resolve(key)).isRegularFile();
        assertThatThrownBy(() -> upload(text)).isInstanceOf(AccountProblem.class);
        var second = service.upload(other,txt("copy.txt",text),OWNED,"");
        assertThat(key(second.id())).isNotEqualTo(key);
        assertThatThrownBy(() -> service.preview(other,id,0,1)).isInstanceOf(AccountProblem.class);
        assertThatThrownBy(() -> service.edit(other,id,pending.version(),"Stolen","")).isInstanceOf(AccountProblem.class);
        pipeline.processNext();
        pipeline.processNext();
        var ready = service.get(owner,id);
        assertThat(ready.status()).isEqualTo("READY");
        assertThat(service.preview(owner,id,0,1)).containsExactly(new DocumentService.Passage(id,0,1,"My\npassage"));
        assertThatThrownBy(() -> service.remove(owner,id,pending.version())).isInstanceOf(AccountProblem.class);
        var edited = service.edit(owner,id,ready.version(),"First draft","Essays");
        assertThat(service.list(owner,"draft","Essays",0,10).items()).hasSize(1);
        UUID chunk = sql.queryForObject("SELECT id FROM document_chunks WHERE document_id=?",UUID.class,id);
        // Do not commit the model registration. Other constraint tests use a different dimension.
        tx.executeWithoutResult(status -> {
            embeddings.store(owner,chunk,new float[]{1,2,3});
            entityManager.flush();
            assertThat(sql.queryForObject("SELECT count(*) FROM chunk_embeddings WHERE chunk_id=?",Integer.class,chunk)).isOne();
            service.remove(owner,id,edited.version());
            assertThat(sql.queryForObject("SELECT count(*) FROM document_chunks WHERE document_id=?",Integer.class,id)).isZero();
            assertThat(sql.queryForObject("SELECT count(*) FROM chunk_embeddings WHERE chunk_id=?",Integer.class,chunk)).isZero();
            assertThat(sql.queryForObject("SELECT count(*) FROM document_file_deletions WHERE storage_key=?",Integer.class,key)).isOne();
            status.setRollbackOnly();
        });
        assertThat(sql.queryForObject("SELECT count(*) FROM document_file_deletions WHERE storage_key=?",Integer.class,key)).isZero();
        service.remove(owner,id,edited.version());
        for (int i=0;i<3;i++) pipeline.cleanup();
        assertThat(Files.exists(settings.directory().resolve(key))).isFalse();
        assertThat(service.get(other,second.id()).status()).isEqualTo("READY");
    }

    @Test
    void failuresAreRetryableAndOldLeasesCannotPublish() throws IOException {
        var pending = upload("Recover me");
        UUID id = pending.id();
        var broken = mock(DocumentStorage.class);
        when(broken.read(any(),anyInt())).thenThrow(new IOException());
        var failing = new DocumentPipeline(sql,tx,broken,settings,pdf);
        for (int i=0;i<3;i++) {
            sql.update("UPDATE documents SET available_at=now() WHERE id=?",id);
            failing.processNext();
        }
        var failed = service.get(owner,id);
        assertThat(failed.retryable()).isTrue();
        service.retry(owner,id,failed.version());
        sql.update("UPDATE documents SET status='PROCESSING',lease=gen_random_uuid(),available_at=now() WHERE id=?",id);
        pipeline.processNext();
        assertThat(service.get(owner,id).chunks()).isEqualTo(1);
        var race = upload("Deleted before publication");
        doAnswer(call -> {
            sql.update("DELETE FROM documents WHERE id=?",race.id());
            return "Deleted before publication".getBytes();
        }).when(broken).read(eq(UUID.fromString(key(race.id()))),anyInt());
        failing.processNext();
        assertThat(sql.queryForObject("SELECT count(*) FROM document_chunks WHERE document_id=?",Integer.class,race.id())).isZero();
    }

    @Test
    void failedStorageWriteAndAccountDeletionQueueCleanup() throws IOException {
        var broken = mock(DocumentStorage.class);
        doThrow(new IOException()).when(broken).put(any(),any());
        var writer = new DocumentService(sql, settings, broken, tx);
        assertThatThrownBy(() -> writer.upload(owner,txt("file.txt","new"),OWNED,"")).isInstanceOf(AccountProblem.class);
        assertThat(service.list(owner,"","",0,1).items()).isEmpty();
        var saved = upload("new");
        String key = key(saved.id());
        sql.update("DELETE FROM users WHERE id=?",owner);
        assertThat(sql.queryForObject("SELECT count(*) FROM document_file_deletions WHERE storage_key=?",Integer.class,key)).isOne();
        doThrow(new IOException()).when(broken).delete(any());
        var failing = new DocumentPipeline(sql,tx,broken,settings,pdf);
        for(int i=0;i<4;i++) failing.cleanup();
        assertThat(sql.queryForObject("SELECT attempts FROM document_file_deletions WHERE storage_key=?",Integer.class,key)).isPositive();
        sql.update("UPDATE document_file_deletions SET available_at=now()");
        for(int i=0;i<4;i++) pipeline.cleanup();
        assertThat(settings.directory().resolve(key)).doesNotExist();
    }

    private byte[] fixture(boolean withText, boolean locked) throws IOException {
        try(var file=new PDDocument(); var bytes=new ByteArrayOutputStream()) {
            file.addPage(new PDPage());
            var page = new PDPage();
            file.addPage(page);
            if (withText) {
                try (var out = new PDPageContentStream(file,page)) {
                    out.beginText();
                    out.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),12);
                    out.newLineAtOffset(60,600);
                    out.showText("Page two");
                    out.endText();
                }
            }
            if (locked) {
                var password = UUID.randomUUID().toString();
                file.protect(new StandardProtectionPolicy(password,password,new AccessPermission()));
            }
            file.save(bytes);
            return bytes.toByteArray();
        }
    }

    private DocumentService.View processPdf(byte[] bytes) {
        var pending = service.upload(owner,new MockMultipartFile("file","essay.pdf","application/pdf",bytes),OWNED,"");
        pipeline.processNext();
        return service.get(owner,pending.id());
    }

    @Test
    void extractsPdfPagesAndDistinguishesMissingTextEncryptionAndCorruption() throws IOException {
        var ready = processPdf(fixture(true,false));
        assertThat(ready.status()).as("failure %s",ready.failure()).isEqualTo("READY");
        assertThat(ready.pages()).isEqualTo(2);
        assertThat(service.preview(owner,ready.id(),0,2))
                .containsExactly(new DocumentService.Passage(ready.id(),0,2,"Page two"));
        assertThat(processPdf(fixture(false,false)).status()).isEqualTo("OCR_REQUIRED");
        assertThat(processPdf(fixture(true,true)).failure()).isEqualTo("PASSWORD_PROTECTED");
        assertThat(processPdf("%PDF-1.7\ninvalid".getBytes()).failure()).isEqualTo("CORRUPT_PDF");
    }
}
