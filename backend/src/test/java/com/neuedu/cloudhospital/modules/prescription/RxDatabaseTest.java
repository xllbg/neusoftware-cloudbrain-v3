package com.neuedu.cloudhospital.modules.prescription;

import java.util.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import com.neuedu.cloudhospital.modules.prescription.controller.PrescriptionController;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.Prompt;
import com.neuedu.cloudhospital.modules.prescription.service.impl.RxAssistant;
import java.math.BigDecimal;
import java.util.function.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import com.neuedu.cloudhospital.modules.prescription.dto.Requests.*;
import com.neuedu.cloudhospital.modules.prescription.facade.RxQueries;
import com.neuedu.cloudhospital.modules.prescription.mapper.RxMapper;
import com.neuedu.cloudhospital.modules.prescription.service.*;
import com.neuedu.cloudhospital.modules.prescription.service.impl.RxWorkflow;
import com.neuedu.cloudhospital.shared.dto.*;
import com.neuedu.cloudhospital.shared.api.*;
import com.neuedu.cloudhospital.shared.enums.*;
import com.neuedu.cloudhospital.modules.prescription.enums.DrugRisk;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="RX_IT",matches="true")
@SpringBootTest
@ActiveProfiles("mysql")
@Transactional
class RxDatabaseTest {
    @TestConfiguration
    static class Partners {
        @Bean ChatModel testChatModel() { return mock(ChatModel.class); }
        @Bean EncounterApi visits() { return mock(EncounterApi.class); }
        @Bean HealthProfileQueryApi profiles() { return mock(HealthProfileQueryApi.class); }
        @Bean MedicalRecordQueryApi records() { return mock(MedicalRecordQueryApi.class); }
        @Bean ReceiptPort receipts() {
            return new ReceiptPort() {
                public <T> Optional<T> replay(long user,String op,String key,Object req,Class<T> type) {
                    return Optional.empty();
                }
                public <T> T once(long user,String op,String key,Object req,Class<T> type,Supplier<T> work) {
                    return work.get();
                }
            };
        }
    }
    @Autowired ObjectMapper json;
    @Autowired PrescriptionController controller;
    @Autowired ChatModel model;
    @Autowired RxAssistant assistant;
    @Autowired RxWorkflow workflow;
    @Autowired RxQueries queries;
    @Autowired RxMapper db;
    @Autowired EncounterApi visits;
    @Autowired HealthProfileQueryApi profiles;
    @Autowired MedicalRecordQueryApi records;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    private long dx;
    private PrescriptionItemDTO item(String code) {
        var drug=db.search(code).get(0);
        return new PrescriptionItemDTO(drug.id(),drug.name(),"模拟量","模拟频次","模拟途径","模拟疗程",BigDecimal.ONE,drug.unit());
    }
    private void login(long doctor) {
        var principal=new CurrentUserDTO(11L,Role.DOCTOR,null,doctor);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal,null,List.of()));
    }
    @BeforeEach void setup() {
        reset(visits,profiles,records,model);
        login(201);
        var visit=new EncounterDTO(601L,101L,201L,301L,501L,EncounterStatus.IN_PROGRESS);
        when(visits.getEncounter(601L)).thenReturn(visit);
        when(visits.withWriteLock(eq(601L),any())).thenAnswer(call->
            call.<Function<EncounterDTO,Object>>getArgument(1).apply(visit));
        when(profiles.getHealthProfile(101L)).thenReturn(new HealthProfileDTO(101L,null,List.of(),List.of()));
        dx=workflow.diagnose(new Diagnosis(601L,"DEMO01","模拟诊断",true),"dx").diagnosisId();
    }
    @AfterEach void clear(){ SecurityContextHolder.clearContext(); }

    private MockMvc mvc;
    private JsonNode request(MockHttpServletRequestBuilder builder, Object body) throws Exception {
        if(body!=null) builder.contentType("application/json").content(json.writeValueAsBytes(body));
        var response=mvc.perform(builder.header("Idempotency-Key",UUID.randomUUID().toString()))
                .andReturn().getResponse();
        assertEquals(200,response.getStatus(),response.getContentAsString());
        var envelope=json.readTree(response.getContentAsByteArray());
        assertEquals(0,envelope.path("code").asInt(-1));
        return envelope.get("data");
    }

    @Test void exerciseHttpContractWithTestPartners() throws Exception {
        mvc=MockMvcBuilders.standaloneSetup(controller)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();
        String path="/api/v1/prescriptions";
        var line=item("DEMO-A");
        when(model.call(anyString())).thenReturn(
            json.writeValueAsString(List.of(Map.of("diagnosisName","模拟诊断","reason","虚构病例"))),
            json.writeValueAsString(List.of(line)));
        var suggested=request(post(path+"/diagnosis-suggestions"),
            Map.of("encounterId","601","chiefComplaint","示例","presentIllness","示例"));
        assertEquals("模拟诊断",suggested.get(0).get("diagnosisName").asText());
        var diagnosis=request(post(path+"/diagnoses"),new Diagnosis(601,"DEMO01","模拟诊断",true));
        assertTrue(diagnosis.get("diagnosisId").isTextual());
        var plan=new Plan(601,diagnosis.get("diagnosisId").asLong());
        assertTrue(request(get(path+"/diagnoses?encounterId=601"),null).get("total").asInt()>=1);
        assertEquals(1,request(get(path+"/drugs?keyword=DEMO-A"),null).size());
        assertTrue(request(post(path+"/drug-recommendations"),plan).size()>=1);
        var draft=request(post(path+"/drafts"),plan);
        long id=draft.get("prescriptionId").asLong();
        assertEquals("DRAFT",request(get(path+"/"+id),null).get("status").asText());
        var bad=List.of(line,item("DEMO-B"));
        assertEquals("BLOCK",request(post(path+"/safety-checks"),new Check(601,plan.diagnosisId(),bad)).get("risk").asText());
        var edit=request(put(path+"/"+id),new Edit(1,List.of(item("DEMO-C"))));
        assertEquals(2,edit.get("version").asInt());
        when(model.call(any(Prompt.class))).thenReturn(requestSave(id,2));
        var saved=request(post(path+"/"+id+"/confirm"),new Confirm(2,true));
        assertEquals("CONFIRMED",saved.get("status").asText());
        assertEquals(1,request(get(path+"?encounterId=601&status=CONFIRMED"),null).get("total").asInt());
    }

    @Test void handoff() {
        var line=item("DEMO-A");
        var draft=workflow.draft(new Plan(601L,dx),List.of(line,item("DEMO-B")),"make");
        assertTrue(queries.hasDrafts(601L));
        assertTrue(queries.listConfirmedPrescriptions(601L).isEmpty());
        var v2=workflow.edit(draft.prescriptionId(),new Edit(1,List.of(line)));
        var saved=workflow.confirm(v2.prescriptionId(),new Confirm(2,true),"confirm");
        assertEquals(3,saved.version());
        var history=workflow.history(saved.prescriptionId());
        assertEquals(List.of(3,2,1),history.stream().map(v->v.prescription().version()).toList());
        assertEquals(DrugRisk.BLOCK,history.get(2).evidence().risk());
        assertEquals(2,history.get(2).prescription().items().size());
        assertEquals(DrugRisk.PASS,history.get(0).evidence().risk());
        assertEquals(1,history.get(0).prescription().items().size());
        assertThrows(RxFailure.class,()->workflow.evidence(saved.prescriptionId(),1));
        login(202);
        assertThrows(RxFailure.class,()->workflow.history(saved.prescriptionId()));
        login(201);
        assertNotNull(saved.confirmedAt());
        assertFalse(queries.hasDrafts(601L));
        assertEquals(List.of(saved),queries.listConfirmedPrescriptions(601L));
        assertEquals(dx,queries.listConfirmedDiagnoses(601L).get(0).diagnosisId());
    }
    @Test void recheckAfterProfileChange() {
        var rx=workflow.draft(new Plan(601L,dx),List.of(item("DEMO-B")),"make");
        when(profiles.getHealthProfile(101L)).thenReturn(new HealthProfileDTO(101L,null,List.of(),List.of("DEMO-A")));
        assertEquals(422,assertThrows(RxFailure.class,()->workflow.confirm(rx.prescriptionId(),new Confirm(1,true),"k")).status);
        assertTrue(queries.hasDrafts(601L));
    }
    @Test void denyWrongDoctor() {
        login(202);
        assertEquals(403,assertThrows(RxFailure.class,()->queries.listConfirmedDiagnoses(601L)).status);
    }
    @Test void archivedEncounterIsSealed() {
        when(records.isArchived(601L)).thenReturn(true);
        assertEquals(409,assertThrows(RxFailure.class,()->workflow.draft(new Plan(601L,dx),List.of(item("DEMO-B")),"k")).status);
    }
    @Test void rejectOldVersion() {
        var rx=workflow.draft(new Plan(601L,dx),List.of(item("DEMO-B")),"make");
        assertEquals(409,assertThrows(RxFailure.class,()->workflow.edit(rx.prescriptionId(),new Edit(2,rx.items()))).status);
    }
    @Test void modelCannotSelectAnotherPrescription() {
        var draft=workflow.draft(new Plan(601L,dx),List.of(item("DEMO-A")),"k");
        when(model.call(any(Prompt.class))).thenReturn(requestSave(draft.prescriptionId()+1), requestSave(draft.prescriptionId()));
        assertEquals(502,assertThrows(RxFailure.class,()->assistant.save(draft.prescriptionId(),new Confirm(1,true),"x")).status);
        assertTrue(queries.hasDrafts(601L));
        var result=assistant.save(draft.prescriptionId(),new Confirm(1,true),"x");
        assertEquals(PrescriptionStatus.CONFIRMED,result.status());
    }
    private ChatResponse requestSave(long id) { return requestSave(id,1); }
    private ChatResponse requestSave(long id,int version) {
        var args="{\"prescriptionId\":"+id+",\"version\":"+version+"}";
        var call=new AssistantMessage.ToolCall("test","function","savePrescription",args);
        return new ChatResponse(List.of(new Generation(new AssistantMessage("",Map.of(),List.of(call)))));
    }
    @Test void recommendationsExcludeUncoveredCombinations() {
        when(profiles.getHealthProfile(101L)).thenReturn(new HealthProfileDTO(101L,null,List.of(),List.of("DEMO-A")));
        assertTrue(assistant.recommend(new Plan(601L,dx)).isEmpty());
    }

    @Test void reviewedMultiDrugDraftCanBeConfirmed() throws Exception {
        if(db.exact("LAB-481").isEmpty()){
            var source=java.nio.file.Files.readString(java.nio.file.Path.of("src/test/resources/prescription/004_graph_demo.sql"))
                    .replace("START TRANSACTION;","").replace("COMMIT;","");
            jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection->{
                // Keep fixture writes inside the test transaction.
                org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection,
                        new org.springframework.core.io.ByteArrayResource(source.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                return null;
            });
        }
        var diagnosis=workflow.diagnose(new Diagnosis(601L,"LAB48","模拟诊断",true),"multi-dx");
        var first=item("LAB-481");
        var second=item("LAB-484");
        var clinical=new ClinicalInfoDTO(601L,"模拟主诉","模拟病史",null,"模拟检查",null);
        var input=new RxAssistant.CaseInput(clinical,diagnosis.diagnosisId(),List.of(first.drugId(),second.drugId()));
        when(model.call(anyString())).thenAnswer(call->{
            assertTrue(call.<String>getArgument(0).contains("\"combination\":{\"risk\":\"PASS\""));
            return json.writeValueAsString(List.of(
                    new RxAssistant.Decision(first.drugId(),"模拟依据甲",null,"模拟用量",1,"模拟途径",1,1),
                    new RxAssistant.Decision(second.drugId(),"模拟依据乙",null,"模拟用量",1,"模拟途径",1,1)));
        });
        var draft=assistant.compose(input,"multi-draft").prescription();
        assertEquals(2,draft.items().size());
        doReturn("[{\"decision\":\"PASS\",\"findings\":[]}]").when(model).call(anyString());
        assertEquals("PASS",assistant.aiReview(draft.prescriptionId(),draft.version(),clinical).decision());
        when(model.call(any(Prompt.class))).thenReturn(requestSave(draft.prescriptionId()));
        var saved=assistant.save(draft.prescriptionId(),new Confirm(draft.version(),true),"multi-confirm");
        assertEquals(PrescriptionStatus.CONFIRMED,saved.status());
        assertEquals(2,saved.items().size());
    }

    @Test void recomposeUpdatesExistingDraftAndRejectsStaleVersion() throws Exception {
        var diagnosis=workflow.diagnose(new Diagnosis(601L,"LAB48","模拟诊断",true),"redo-dx");
        var fixture=new org.springframework.core.io.FileSystemResource("src/test/resources/prescription/004_graph_demo.sql");
        var source=java.nio.file.Files.readString(fixture.getFile().toPath())
                .replace("START TRANSACTION;","").replace("COMMIT;","");
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection->{
            org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection,
                    new org.springframework.core.io.ByteArrayResource(source.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            return null;
        });
        var first=item("LAB-481");
        var second=item("LAB-484");
        var initial=workflow.draft(new Plan(601L,diagnosis.diagnosisId()),List.of(first),"redo-original");
        var clinical=new ClinicalInfoDTO(601L,"模拟主诉","模拟病史",null,"模拟检查",null);
        var input=new RxAssistant.CaseInput(clinical,diagnosis.diagnosisId(),List.of(second.drugId()));
        when(model.call(anyString())).thenReturn(json.writeValueAsString(List.of(
                new RxAssistant.Decision(second.drugId(),"模拟依据",null,"模拟用量",1,"模拟途径",1,1))));
        var updated=assistant.recompose(input,"redo",initial.prescriptionId(),initial.version()).prescription();
        assertEquals(initial.prescriptionId(),updated.prescriptionId());
        assertEquals(initial.version()+1,updated.version());
        assertEquals(second.drugId(),updated.items().get(0).drugId());
        assertEquals(409,assertThrows(RxFailure.class,()->assistant.recompose(input,"stale",
                initial.prescriptionId(),initial.version())).status);
    }

    @Test void editAcceptsIntegerQuantityWithoutDecimalPadding() throws Exception {
        mvc=MockMvcBuilders.standaloneSetup(controller)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();
        db.cacheProduct("TEST-INTEGER-QTY","模拟药物","模拟规格","片","模拟成分","教学来源");
        var drug=db.exact("TEST-INTEGER-QTY").get(0);
        var item=new PrescriptionItemDTO(drug.id(),drug.name(),"1 片","每日 1 次","口服","7 天",BigDecimal.ONE,drug.unit());
        var draft=workflow.draft(new Plan(601L,dx),List.of(item),"integer-quantity");
        var row=Map.of("drugId",Long.toString(drug.id()),"drugName",drug.name(),"dosage","1 片",
                "frequency","每日 1 次","route","口服","duration","7 天","quantity","7","unit",drug.unit());
        var saved=request(put("/api/v1/prescriptions/"+draft.prescriptionId()),Map.of("version",1,"items",List.of(row)));
        assertEquals(0,new BigDecimal(saved.path("items").get(0).path("quantity").asText()).compareTo(new BigDecimal("7")));
    }

    @Test void searchesGenericNameAndTabletFormAcrossProductNames() {
        db.cacheProduct("TEST-SEARCH-LORA","氯雷他定·虚构商品锭","锭剂","片","氯雷他定","教学来源");
        db.cacheProduct("TEST-SEARCH-DESLORA","地氯雷他定·虚构商品锭","锭剂","片","地氯雷他定","教学来源");
        db.cacheProduct("TEST-SEARCH-SYRUP","氯雷他定·虚构糖浆","糖浆剂","瓶","氯雷他定","教学来源");
        var matches=assistant.searchDrugKnowledge("氯雷他定片");
        assertTrue(matches.stream().anyMatch(d->d.drugCode().equals("TEST-SEARCH-LORA")));
        assertFalse(matches.stream().anyMatch(d->d.drugCode().equals("TEST-SEARCH-DESLORA")||d.drugCode().equals("TEST-SEARCH-SYRUP")));
    }

    @Test void uncertainCandidateReachesAiAndCanBecomeDraft() throws Exception {
        when(profiles.getHealthProfile(101L)).thenReturn(new HealthProfileDTO(101L,null,null,List.of()));
        db.cacheProduct("TEST-UNCERTAIN","模拟药物甲","模拟规格","片","模拟成分甲","教学来源");
        var drug=db.exact("TEST-UNCERTAIN").get(0);
        jdbc.update("insert into rx_indication(diagnosis_code,drug_id,allowed,reason) values(?,?,true,?)",
                "DEMO01",drug.id(),"虚构关联记录");
        var clinical=new ClinicalInfoDTO(601L,"模拟主诉","模拟病史",null,"模拟检查",null);
        var input=new RxAssistant.CaseInput(clinical,dx,List.of(drug.id()));
        when(model.call(anyString())).thenReturn(
                json.writeValueAsString(List.of(new RxAssistant.Ranking(drug.id(),"模拟理由"))),
                json.writeValueAsString(List.of(new RxAssistant.Decision(drug.id(),"模拟依据",null,"模拟用量",1,"模拟途径",1,1))));
        var recommendations=assistant.rank(input);
        assertEquals(drug.id(),recommendations.get(0).drug().drugId().longValue());
        verify(model).call(org.mockito.ArgumentMatchers.<String>argThat(prompt->prompt.contains("缺少过敏史") && prompt.contains("模拟成分甲")));
        var draft=assistant.compose(input,"uncertain-draft").prescription();
        assertEquals(drug.id(),draft.items().get(0).drugId().longValue());
        assertEquals(DrugRisk.UNKNOWN,workflow.check(new Check(601L,dx,draft.items())).risk());
    }

    @Test void aiApprovalIsBoundToPrescriptionVersionAndProfile() {
        db.cacheProduct("TEST-REVIEW","模拟审核药","模拟规格","片","模拟成分","教学来源");
        var drug=db.exact("TEST-REVIEW").get(0);
        var line=new PrescriptionItemDTO(drug.id(),drug.name(),"模拟用量","每日一次","口服","一天",BigDecimal.ONE,drug.unit());
        var draft=workflow.draft(new Plan(601L,dx),List.of(line),"review-draft");
        var clinical=new ClinicalInfoDTO(601L,"模拟主诉","模拟病史",null,"模拟检查",null);
        assertThrows(RxFailure.class,()->workflow.confirm(draft.prescriptionId(),new Confirm(1,true),"no-review"));
        when(model.call(anyString())).thenReturn("[{\"decision\":\"UNKNOWN\",\"findings\":[]}]");
        assertEquals("UNKNOWN",assistant.aiReview(draft.prescriptionId(),1,clinical).decision());
        assertThrows(RxFailure.class,()->workflow.confirm(draft.prescriptionId(),new Confirm(1,true),"unknown-review"));
        when(model.call(anyString())).thenReturn("[{\"decision\":\"PASS\",\"findings\":[{\"drugs\":[\"模拟审核药\"],\"reason\":\"存在冲突\"}]}]");
        assertEquals(502,assertThrows(RxFailure.class,()->assistant.aiReview(draft.prescriptionId(),1,clinical)).status);
        assertThrows(RxFailure.class,()->workflow.confirm(draft.prescriptionId(),new Confirm(1,true),"contradictory-review"));
        when(model.call(anyString())).thenReturn("[{\"decision\":\"PASS\",\"findings\":[]}]");
        assertEquals("PASS",assistant.aiReview(draft.prescriptionId(),1,clinical).decision());
        var changed=workflow.edit(draft.prescriptionId(),new Edit(1,List.of(line)));
        assertThrows(RxFailure.class,()->workflow.confirm(changed.prescriptionId(),new Confirm(2,true),"old-review"));
        assertEquals("PASS",assistant.aiReview(changed.prescriptionId(),2,clinical).decision());
        when(profiles.getHealthProfile(101L)).thenReturn(new HealthProfileDTO(101L,"病史变更",List.of(),List.of()));
        assertThrows(RxFailure.class,()->workflow.confirm(changed.prescriptionId(),new Confirm(2,true),"old-profile"));
        assertEquals("PASS",assistant.aiReview(changed.prescriptionId(),2,clinical).decision());
        assertEquals(PrescriptionStatus.CONFIRMED,workflow.confirm(changed.prescriptionId(),new Confirm(2,true),"approved").status());
    }

    @Test void aiFailureAndTimeoutReturnErrorsAndInvalidatePriorPass() throws Exception {
        mvc=MockMvcBuilders.standaloneSetup(controller)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();
        db.cacheProduct("TEST-AI-ERROR","模拟用药","模拟规格","片","模拟成分","教学来源");
        var drug=db.exact("TEST-AI-ERROR").get(0);
        var line=new PrescriptionItemDTO(drug.id(),drug.name(),"1 片","每日 1 次","口服","1 天",BigDecimal.ONE,drug.unit());
        var draft=workflow.draft(new Plan(601L,dx),List.of(line),"failure-draft");
        var clinical=new ClinicalInfoDTO(601L,"模拟主诉","模拟病史",null,"模拟检查",null);
        when(model.call(anyString())).thenReturn("[{\"decision\":\"PASS\",\"findings\":[]}]");
        assertEquals("PASS",assistant.aiReview(draft.prescriptionId(),1,clinical).decision());
        var body=Map.of("version",1,"clinical",Map.of("encounterId","601","chiefComplaint","模拟主诉","presentIllness","模拟病史"));
        reset(model);
        when(model.call(anyString())).thenThrow(new RuntimeException(new java.net.SocketTimeoutException("timeout")));
        var timeout=mvc.perform(post("/api/v1/prescriptions/"+draft.prescriptionId()+"/ai-review")
                .contentType("application/json").content(json.writeValueAsBytes(body))).andReturn().getResponse();
        assertEquals(504,timeout.getStatus());
        assertEquals(60004,json.readTree(timeout.getContentAsByteArray()).path("code").asInt());
        assertEquals("AI_ERROR",db.latestAuditRisk(draft.prescriptionId(),1));
        assertThrows(RxFailure.class,()->workflow.confirm(draft.prescriptionId(),new Confirm(1,true),"failed-check"));
        reset(model);
        when(model.call(anyString())).thenThrow(new RuntimeException("model unavailable"));
        var failure=mvc.perform(post("/api/v1/prescriptions/"+draft.prescriptionId()+"/ai-review")
                .contentType("application/json").content(json.writeValueAsBytes(body))).andReturn().getResponse();
        assertEquals(502,failure.getStatus());
        assertEquals(60002,json.readTree(failure.getContentAsByteArray()).path("code").asInt());
        assertEquals("AI_ERROR",db.latestAuditRisk(draft.prescriptionId(),1));
        assertEquals(502,assertThrows(RxFailure.class,()->assistant.suggest(clinical)).status);
        reset(model);
        when(model.call(anyString())).thenThrow(new RuntimeException(new java.net.http.HttpTimeoutException("timeout")));
        assertEquals(504,assertThrows(RxFailure.class,()->assistant.suggest(clinical)).status);
    }

    @Test @EnabledIfEnvironmentVariable(named="RX_REAL_AI",matches="true")
    void liveModelReviewsVirtualPrescription() {
        var api=org.springframework.ai.openai.api.OpenAiApi.builder()
                .baseUrl("https://api.deepseek.com").apiKey(System.getenv("DEEPSEEK_API_KEY")).build();
        var real=org.springframework.ai.openai.OpenAiChatModel.builder().openAiApi(api)
                .defaultOptions(org.springframework.ai.openai.OpenAiChatOptions.builder()
                        .model(System.getenv("DEEPSEEK_MODEL")).build()).build();
        var responseReceived=new java.util.concurrent.atomic.AtomicBoolean();
        when(model.call(anyString())).thenAnswer(call->{
            var response=real.call(call.<String>getArgument(0));
            responseReceived.set(true);
            return response;
        });
        db.cacheProduct("TEST-LIVE-REVIEW","虚构药物甲","虚构规格","片","虚构成分甲","教学来源");
        var drug=db.exact("TEST-LIVE-REVIEW").get(0);
        var line=new PrescriptionItemDTO(drug.id(),drug.name(),"模拟用量","每日一次","口服","一天",BigDecimal.ONE,drug.unit());
        var draft=workflow.draft(new Plan(601L,dx),List.of(line),"live-review");
        var clinical=new ClinicalInfoDTO(601L,"虚构主诉","虚构病史",null,"虚构检查",null);
        var result=assistant.aiReview(draft.prescriptionId(),1,clinical);
        assertTrue(responseReceived.get(),"未取得真实模型响应");
        assertTrue(List.of("PASS","WARNING","BLOCK","UNKNOWN").contains(result.decision()));
        assertEquals("AI_"+result.decision(),db.latestAuditRisk(draft.prescriptionId(),1));
    }

    @Test void verifiedAliasIsReusedWhenComposingTheDraft() throws Exception {
        var index=new TrainingIndex(java.nio.file.Path.of("../database/prescription/training/rules.txt"));
        var previous=org.springframework.test.util.ReflectionTestUtils.getField(assistant,"training");
        org.springframework.test.util.ReflectionTestUtils.setField(assistant,"training",index);
        try {
            db.cacheProduct("TW-ALIAS-DEMO","模拟别名药","模拟规格","片","模拟成分","教学来源");
            long drugId=db.exact("TW-ALIAS-DEMO").get(0).id();
            jdbc.update("insert into rx_indication(diagnosis_code,drug_id,allowed,reason) values(?,?,true,?)",
                    "B35.3",drugId,"虚构关联记录");
            long id=workflow.diagnose(new Diagnosis(601L,"B35.3","未收录的演练病名",true),"alias-dx").diagnosisId();
            var clinical=new ClinicalInfoDTO(601L,"模拟主诉","模拟病史",null,null,null);
            when(model.call(anyString())).thenReturn("[{\"terms\":[\"头痛\",\"足癣\"]}]",
                    json.writeValueAsString(List.of(new RxAssistant.Ranking(drugId,"模拟理由"))),
                    json.writeValueAsString(List.of(new RxAssistant.Decision(drugId,"模拟理由",null,
                            "模拟用量",1,"模拟途径",1,1))));
            var recommended=assistant.rank(new RxAssistant.CaseInput(clinical,id,List.of()));
            assertEquals(drugId,recommended.get(0).drug().drugId().longValue());
            assertEquals("足癣",db.diagnosisAlias(id));
            var draft=assistant.compose(new RxAssistant.CaseInput(clinical,id,List.of(drugId)),"alias-draft");
            assertEquals(drugId,draft.prescription().items().get(0).drugId().longValue());
            verify(model,times(3)).call(anyString());
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(assistant,"training",previous);
        }
    }
    @Test void pathEvaluation() {
        var graph=new SafetyReview(db);
        var target=db.search("LAB-482").get(0);
        var empty=List.<String>of();
        record Example(List<String> history,DrugRisk expected) {}
        var examples=List.of(new Example(List.of("溪桥片"),DrugRisk.BLOCK),
            new Example(List.of("成分 M"),DrugRisk.BLOCK),new Example(List.of("成分 K"),DrugRisk.BLOCK),
            new Example(List.of("云杉片"),DrugRisk.BLOCK),new Example(List.of("LAB-481"),DrugRisk.BLOCK),
            new Example(List.of("青禾片"),DrugRisk.PASS),new Example(empty,DrugRisk.PASS),
            new Example(List.of("未收录"),DrugRisk.UNKNOWN),new Example(null,DrugRisk.UNKNOWN));
        int direct=0,viaGraph=0;
        for(var sample:examples){
            var labels=sample.history();
            var profile=new HealthProfileDTO(101L,null,labels,empty);
            var trace=graph.retrieve("LAB48",profile,target);
            // Compare literal product/primary-ingredient matching to a multi-ingredient traversal.
            var simple=labels==null?DrugRisk.UNKNOWN:
                labels.stream().anyMatch(v->v.equals(target.name())||v.equals(target.drugCode())||v.equals(target.ingredient()))
                    ?DrugRisk.BLOCK:DrugRisk.PASS;
            if(simple==sample.expected()) direct++;
            if(trace.risk()==sample.expected()) viaGraph++;
            if(labels!=null && labels.contains("云杉片"))
                assertEquals(List.of("溪桥片","成分 K","云杉片","过敏史"),trace.paths().get(0).nodes());
            assertEquals(sample.expected(),trace.risk());
        }
        System.out.printf("RX evaluation: literal=%d/%d graph=%d/%d%n",direct,examples.size(),viaGraph,examples.size());
    }

    @Test void incompleteDraftCannotInvokeSaveTool() {
        var line=item("DEMO-B");
        var pending=new PrescriptionItemDTO(line.drugId(),line.drugName(),"待医生核定",line.frequency(),
                line.route(),line.duration(),line.quantity(),line.unit());
        var draft=workflow.draft(new Plan(601L,dx),List.of(pending),"pending");
        assertEquals(422,assertThrows(RxFailure.class,()->assistant.save(draft.prescriptionId(),new Confirm(1,true),"block")).status);
        assertTrue(queries.hasDrafts(601L));
    }

    @Test void graphEvidenceReachesDraftPrompt() {
        var line=item("DEMO-B");
        String proposal;
        try { proposal=json.writeValueAsString(List.of(line)); }
        catch(Exception e) { throw new AssertionError(e); }
        when(model.call(anyString())).thenReturn(proposal);
        assistant.draft(new Plan(601L,dx),"grounded");
        verify(model).call(argThat((String prompt)->prompt.contains("paths") && prompt.contains("模拟成分乙")
                && prompt.contains("教学规则-v1") && !prompt.contains("patientId")));
    }

    @Test void openAiWireFormatCarriesEvidence() throws Exception {
        var endpoint=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        var wire=new java.util.concurrent.atomic.AtomicReference<String>();
        String content=json.writeValueAsString(List.of(item("DEMO-B")));
        var answer=Map.of("id","case-48","object","chat.completion","created",1,"model","local",
                "choices",List.of(Map.of("index",0,"finish_reason","stop",
                "message",Map.of("role","assistant","content",content))));
        byte[] encoded=json.writeValueAsBytes(answer);
        endpoint.createContext("/v1/chat/completions", exchange->{
            wire.set(new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(200,encoded.length);
            try(var out=exchange.getResponseBody()){ out.write(encoded); }
        });
        endpoint.start();
        try {
            var api=org.springframework.ai.openai.api.OpenAiApi.builder()
                    .baseUrl("http://127.0.0.1:"+endpoint.getAddress().getPort()).apiKey("local-test").build();
            var chat=org.springframework.ai.openai.OpenAiChatModel.builder().openAiApi(api)
                    .defaultOptions(org.springframework.ai.openai.OpenAiChatOptions.builder().model("local").build()).build();
            when(model.call(anyString())).thenAnswer(call->chat.call(call.<String>getArgument(0)));
            var draft=assistant.draft(new Plan(601L,dx),"local-http");
            String sent=json.readTree(wire.get()).at("/messages/0/content").asText();
            assertTrue(sent.contains("模拟成分乙") && sent.contains("paths") && sent.contains("教学规则-v1"));
            assertFalse(sent.contains("patientId") || sent.contains("encounterId"));
            assertEquals("模拟药物乙",draft.items().get(0).drugName());
        } finally { endpoint.stop(0); }
    }

    @Test void ruleCoverage() {
        var a=item("DEMO-A"); var c=item("DEMO-C");
        assertEquals(DrugRisk.WARNING,workflow.check(new Check(601,dx,List.of(c,a))).risk());
        assertEquals(DrugRisk.UNKNOWN,workflow.check(new Check(601,dx,List.of(c,item("DEMO-B")))).risk());
        when(profiles.getHealthProfile(101L)).thenReturn(new HealthProfileDTO(101L,null,List.of("模拟成分甲"),null));
        assertEquals(DrugRisk.BLOCK,workflow.check(new Check(601,dx,List.of(a))).risk());
    }
}
