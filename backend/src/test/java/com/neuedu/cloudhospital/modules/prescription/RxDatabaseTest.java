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
    @Test void ruleCoverage() {
        var a=item("DEMO-A"); var c=item("DEMO-C");
        assertEquals(DrugRisk.WARNING,workflow.check(new Check(601,dx,List.of(c,a))).risk());
        assertEquals(DrugRisk.UNKNOWN,workflow.check(new Check(601,dx,List.of(c,item("DEMO-B")))).risk());
        when(profiles.getHealthProfile(101L)).thenReturn(new HealthProfileDTO(101L,null,List.of("模拟成分甲"),null));
        assertEquals(DrugRisk.BLOCK,workflow.check(new Check(601,dx,List.of(a))).risk());
    }
}
