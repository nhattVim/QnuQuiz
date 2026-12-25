package com.example.qnuquiz.service;

import com.example.qnuquiz.entity.*;
import com.example.qnuquiz.repository.*;
import com.example.qnuquiz.security.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import java.net.URI;
import java.net.http.*;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named="QNUQUIZ_R2_LIVE_TEST",matches="true")
@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:qnuquiz_r2_qa;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa","spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop","spring.jpa.show-sql=false",
    "spring.sql.init.mode=never","spring.h2.console.enabled=false",
    "jwt.secret=qa-only-local-test-jwt-key-0123456789abcdef0123456789abcdef",
    "admin.username=r2_qa_admin","admin.password=qa-only-local-test"
})
@AutoConfigureMockMvc
class R2ApiLiveTest {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ExamRepository exams;
    @Autowired QuestionRepository questions;
    @Autowired MediaFileRepository media;
    @Autowired StudentRepository students;
    @Autowired ExamAttemptRepository attempts;
    @Autowired JwtUtil jwt;
    @Autowired ObjectMapper json;
    @Autowired R2StorageService r2;
    @Autowired TransactionTemplate tx;
    private static final byte[] PNG=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+fE2sAAAAASUVORK5CYII=");
    private final HttpClient http=HttpClient.newHttpClient();

    private Users person(String role) {
        Users u=new Users();
        u.setUsername("r2qa_"+UUID.randomUUID().toString().replace("-",""));
        u.setPasswordHash("qa-only"); u.setRole(role); u.setStatus("ACTIVE");
        u.setCreatedAt(new Timestamp(System.currentTimeMillis())); u.setUpdatedAt(u.getCreatedAt());
        return users.saveAndFlush(u);
    }
    private String auth(Users u){return "Bearer "+jwt.generateToken(u.getUsername());}
    private MockMultipartFile file(){return new MockMultipartFile("file","test.png","image/png",PNG);}
    private URI url(String ref,Users who) throws Exception {
        return URI.create(json.readTree(mvc.perform(get("/api/storage/url").header("Authorization",auth(who))
            .param("ref",ref)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("url").asText());
    }
    private int getStatus(URI uri) throws Exception {
        return http.send(HttpRequest.newBuilder(uri).GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode();
    }
    private void verifyBytes(URI uri) throws Exception {
        var reply=http.send(HttpRequest.newBuilder(uri).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200,reply.statusCode()); assertArrayEquals(PNG,reply.body());
    }
    @Test void rollbackRemovesNewObject() throws Exception {
        var ref=new java.util.concurrent.atomic.AtomicReference<String>();
        try {
            assertThrows(IllegalStateException.class,()->tx.executeWithoutResult(t->{
                ref.set(r2.upload(file(),"media/999999999",false).ref());
                throw new IllegalStateException("simulated DB failure after PUT");
            }));
            assertNotNull(ref.get());
            assertEquals(404,getStatus(URI.create(r2.signedReadUrl(ref.get()))));
        } finally {
            if(ref.get()!=null) tx.executeWithoutResult(t->r2.deleteAfterCommit(ref.get()));
        }
    }
    @Test void authenticatedUploadReadDeleteAndAvatarReplacement() throws Exception {
        var teacher=person("TEACHER");var other=person("TEACHER");var student=person("STUDENT");
        var exam=new Exams();exam.setUsers(teacher);exam.setTitle("QA exam");exam.setStatus("DRAFT");
        exam.setCreatedAt(new Timestamp(System.currentTimeMillis()));exam.setUpdatedAt(exam.getCreatedAt());
        exam=exams.saveAndFlush(exam);
        var question=new Questions();question.setExams(exam);question.setUsers(teacher);
        question.setContent("QA question");question.setType("SINGLE_CHOICE");
        question.setCreatedAt(new Timestamp(System.currentTimeMillis()));question.setUpdatedAt(question.getCreatedAt());
        question=questions.saveAndFlush(question);
        String id=String.valueOf(question.getId());
        var learner=new Students(); learner.setUsers(student);
        learner.setStudentCode("QA"+UUID.randomUUID().toString().replace("-",""));
        learner.setCreatedAt(new Timestamp(System.currentTimeMillis()));learner=students.saveAndFlush(learner);
        String mediaRef=null,avatar1=null,avatar2=null;
        try {
            mvc.perform(multipart("/api/media-files/upload").file(file()).param("questionId",id))
                .andExpect(status().isForbidden());
            mvc.perform(multipart("/api/media-files/upload").file(file()).param("questionId",id).header("Authorization",auth(student)))
                .andExpect(status().isForbidden());
            mvc.perform(multipart("/api/media-files/upload").file(file()).param("questionId",id).header("Authorization",auth(other)))
                .andExpect(status().isForbidden());
            var uploaded=json.readTree(mvc.perform(multipart("/api/media-files/upload").file(file()).param("questionId",id)
                .header("Authorization",auth(teacher))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
            long mediaId=uploaded.get("id").asLong(); mediaRef=uploaded.get("fileUrl").asText();
            assertTrue(mediaRef.startsWith("r2://qnuquiz/media/"+id+"/"));
            assertEquals(mediaRef,media.findById(mediaId).orElseThrow().getFileUrl());
            mvc.perform(get("/api/storage/url").param("ref",mediaRef)).andExpect(status().isForbidden());
            mvc.perform(get("/api/storage/url").header("Authorization",auth(student)).param("ref","r2://qlcv/forbidden.png"))
                .andExpect(status().isBadRequest());
            var unknown="r2://qnuquiz/media/"+id+"/"+UUID.randomUUID()+".png";
            mvc.perform(get("/api/storage/url").header("Authorization",auth(student)).param("ref",unknown))
                .andExpect(status().isNotFound());
            mvc.perform(get("/api/storage/url").header("Authorization",auth(student)).param("ref",mediaRef))
                .andExpect(status().isForbidden()); // draft
            mvc.perform(get("/api/storage/url").header("Authorization",auth(other)).param("ref",mediaRef))
                .andExpect(status().isForbidden()); // unrelated teacher
            verifyBytes(url(mediaRef,teacher)); // owner can preview draft
            exam.setStatus("PUBLISHED");
            exam.setStartTime(new Timestamp(System.currentTimeMillis()-60_000));
            exam.setEndTime(new Timestamp(System.currentTimeMillis()+600_000));
            exam=exams.saveAndFlush(exam);
            mvc.perform(get("/api/storage/url").header("Authorization",auth(student)).param("ref",mediaRef))
                .andExpect(status().isForbidden()); // active exam, no own attempt
            var attempt=new ExamAttempts();attempt.setExams(exam);attempt.setStudents(learner);
            attempt.setStartTime(new Timestamp(System.currentTimeMillis()));attempt.setCreatedAt(attempt.getStartTime());
            attempt.setSubmitted(false);attempt=attempts.saveAndFlush(attempt);
            URI mediaUrl=url(mediaRef,student);verifyBytes(mediaUrl);
            mvc.perform(delete("/api/media-files/"+mediaId).header("Authorization",auth(other)))
                .andExpect(status().isForbidden());assertEquals(200,getStatus(mediaUrl));
            mvc.perform(delete("/api/media-files/"+mediaId).header("Authorization",auth(teacher)))
                .andExpect(status().isNoContent());assertFalse(media.existsById(mediaId));
            assertEquals(404,getStatus(mediaUrl));mediaRef=null;
            // Optional real container fixtures (silent/non-sensitive); never stored in Git.
            String fixtureDir = System.getenv("QNUQUIZ_R2_FIXTURE_DIR");
            if (fixtureDir != null && !fixtureDir.isBlank()) {
                for (String filename : new String[]{"qa.mp4","qa.mp3"}) {
                    String mime = filename.endsWith(".mp4") ? "video/mp4" : "audio/mpeg";
                    byte[] fixture = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(fixtureDir, filename));
                    var m=json.readTree(mvc.perform(multipart("/api/media-files/upload")
                        .file(new MockMultipartFile("file", filename, mime, fixture))
                        .param("questionId",id).header("Authorization",auth(teacher)))
                        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
                    long mid=m.get("id").asLong();mediaRef=m.get("fileUrl").asText();
                    assertEquals(mime,m.get("mimeType").asText());
                    URI signed=url(mediaRef,student);
                    var whole=http.send(HttpRequest.newBuilder(signed).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
                    assertEquals(200,whole.statusCode());assertArrayEquals(fixture,whole.body());
                    assertEquals(mime,whole.headers().firstValue("Content-Type").orElse(""));
                    var range=http.send(HttpRequest.newBuilder(signed).header("Range","bytes=0-127")
                        .header("Origin","http://localhost:8765").GET().build(),HttpResponse.BodyHandlers.ofByteArray());
                    assertEquals(206,range.statusCode());
                    assertArrayEquals(java.util.Arrays.copyOf(fixture,128),range.body());
                    assertEquals("bytes 0-127/"+fixture.length,range.headers().firstValue("Content-Range").orElse(""));
                    String allow=range.headers().firstValue("Access-Control-Allow-Origin").orElse("");
                    boolean cors=allow.equals("*")||allow.equals("http://localhost:8765");
                    URI unsigned=new URI(signed.getScheme(), signed.getAuthority(), signed.getPath(), null, null);
                    assertNotEquals(200,getStatus(unsigned));
                    mvc.perform(delete("/api/media-files/"+mid).header("Authorization",auth(teacher)))
                        .andExpect(status().isNoContent());
                    assertFalse(media.existsById(mid));assertEquals(404,getStatus(signed));mediaRef=null;
                    System.out.println("R2 fixture "+filename+" "+fixture.length+" bytes: MIME/GET/Range206/unsigned denied/cleanup PASS; CORS local test origin allowed="+cors);
                }
            }
            // No deletion of old link outside R2; update only authenticated user's avatar.
            student.setAvatarUrl("https://legacy.example.invalid/avatar.png");student=users.saveAndFlush(student);
            avatar1=json.readTree(mvc.perform(multipart("/api/storage/avatar").file(file()).header("Authorization",auth(student)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("avatarUrl").asText();
            assertEquals(avatar1,users.findById(student.getId()).orElseThrow().getAvatarUrl());
            URI old=url(avatar1,teacher);verifyBytes(old);
            mvc.perform(multipart("/api/storage/avatar").file(new MockMultipartFile("file","bad.png","image/png",new byte[]{1}))
                .header("Authorization",auth(student))).andExpect(status().isBadRequest());
            assertEquals(avatar1,users.findById(student.getId()).orElseThrow().getAvatarUrl());
            assertEquals(200,getStatus(old));
            avatar2=json.readTree(mvc.perform(multipart("/api/storage/avatar").file(file()).header("Authorization",auth(student)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("avatarUrl").asText();
            assertNotEquals(avatar1,avatar2);assertEquals(404,getStatus(old));avatar1=null;
            verifyBytes(url(avatar2,teacher));
        } finally {
            for(String ref:new String[]{mediaRef,avatar1,avatar2}) if(ref!=null) tx.executeWithoutResult(t->r2.deleteAfterCommit(ref));
        }
    }
}
