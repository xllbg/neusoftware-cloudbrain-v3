package preview;

import com.neuedu.cloudhospital.CloudHospitalApplication;
import com.neuedu.cloudhospital.shared.dto.*;
import com.neuedu.cloudhospital.shared.enums.*;
import com.neuedu.cloudhospital.shared.api.*;
import com.neuedu.cloudhospital.modules.prescription.service.*;
import com.neuedu.cloudhospital.common.result.ApiResponse;
import com.neuedu.cloudhospital.common.result.PageResult;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import java.util.*;
import java.util.function.*;
import static org.mockito.Mockito.*;

@TestConfiguration
public class ClinicPreview {
    private static final int PORT = Integer.parseInt(System.getenv().getOrDefault("RX_PREVIEW_PORT","18099"));
    private static final String HOST = "127.0.0.1:"+PORT;
    private static final java.nio.file.Path WEB = java.nio.file.Path.of("../frontend/dist").toAbsolutePath().normalize();

    static EncounterDTO visit(long id){if(id<7700||id>9999999999999L)throw new IllegalArgumentException();return new EncounterDTO(id,(id>=8700&&id<=8799)?102L:101L,201L,301L,501L,EncounterStatus.IN_PROGRESS);}
    static final HealthProfileDTO health=new HealthProfileDTO(101L,"无特殊病史",List.of(),List.of());
    // Only the standalone preview provides a tool-capable model until joint integration.
    @Bean
    OpenAiChatModel previewChatModel(@Value("${hospital.ai.base-url}") String url,
                                     @Value("${hospital.ai.api-key}") String key,
                                     @Value("${hospital.ai.model}") String model) {
        var http = java.net.http.HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofSeconds(5)).build();
        var requestFactory = new org.springframework.http.client.JdkClientHttpRequestFactory(http);
        requestFactory.setReadTimeout(java.time.Duration.ofSeconds(30));
        var api = OpenAiApi.builder().baseUrl(url).apiKey(key)
                .restClientBuilder(org.springframework.web.client.RestClient.builder().requestFactory(requestFactory))
                .build();
        return OpenAiChatModel.builder().openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder().model(model).build())
                // One request gives a bounded wait. A manual retry starts a new request.
                .retryTemplate(org.springframework.retry.support.RetryTemplate.builder().maxAttempts(1).build())
                .build();
    }

    @Bean SecurityFilterChain loopback(HttpSecurity http) throws Exception {
        return http.csrf(c->c.disable()).sessionManagement(c->c.sessionCreationPolicy(
            org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
            .addFilterBefore((req,res,chain)->{
                var r=(jakarta.servlet.http.HttpServletRequest)req;
                if(!HOST.equals(r.getHeader("Host"))||
                   (!r.getMethod().equals("GET")&&!("http://"+HOST).equals(r.getHeader("Origin")))) {
                    ((jakarta.servlet.http.HttpServletResponse)res).sendError(403);return;
                }
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    new CurrentUserDTO(11L,Role.DOCTOR,null,201L),null,List.of()));
                chain.doFilter(req,res);
            }, AnonymousAuthenticationFilter.class).authorizeHttpRequests(a->a.anyRequest().authenticated()).build();
    }
    @Bean EncounterApi visits(){
        var m=mock(EncounterApi.class);
        when(m.getEncounter(anyLong())).thenAnswer(call->visit(call.getArgument(0)));
        when(m.withWriteLock(anyLong(),any())).thenAnswer(call->call.<Function<EncounterDTO,Object>>getArgument(1).apply(visit(call.getArgument(0))));
        return m;
    }
    @Bean MedicalRecordQueryApi records(){return mock(MedicalRecordQueryApi.class);}
    static final HealthProfileDTO allergy=new HealthProfileDTO(102L,"无特殊病史",List.of("西替利嗪"),List.of());
    @Bean HealthProfileQueryApi profiles(){return id->id==102L?allergy:health;}
    @Bean ReceiptPort receipts(){
        return new ReceiptPort(){
            Map<String,Object[]> cache=new HashMap<>();
            @SuppressWarnings("unchecked")
            public synchronized <T> Optional<T> replay(long user,String op,String key,Object req,Class<T> t){
                var old=cache.get(op+":"+key);
                if(old!=null&&!old[0].equals(req))throw new RxFailure(409,"请求已改变");
                return old==null?Optional.empty():Optional.of((T)old[1]);
            }
            public synchronized <T> T once(long user,String op,String key,Object req,Class<T> t,Supplier<T> write){
                return replay(user,op,key,req,t).orElseGet(()->{
                    T result=write.get();
                    cache.put(op+":"+key,new Object[]{req,result});return result;
                });
            }
        };
    }
    @RestController
    static class Partners {
        @GetMapping("/api/v1/triage/encounters/{id}/summary")
        ApiResponse<?> summary(@PathVariable("id") long id){
            if(id<8750 || id>8799) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND);
            return new ApiResponse<>(0,"ok",new TriageSummaryDTO(id,"鼻痒、喷嚏一周",List.of("鼻痒","喷嚏","流清涕"),"一周",301L),"test");
        }
        private final MedicalRecordSummaryDTO prior=new MedicalRecordSummaryDTO(510L,500L,102L,201L,RecordStatus.ARCHIVED,1,
            java.time.OffsetDateTime.parse("2025-04-01T10:00:00+08:00"));
        @GetMapping("/api/v1/records")
        ApiResponse<?> records(@RequestParam("patientId") long patient,@RequestParam("pageNum") int page){
            var rows=patient==102 && page==1?List.of(prior):List.<MedicalRecordSummaryDTO>of();
            return new ApiResponse<>(0,"ok",new PageResult<>(rows,patient==102?1:0,page,10),"test");
        }
        @GetMapping("/api/v1/records/510")
        ApiResponse<?> prior(){
            return new ApiResponse<>(0,"ok",Map.of("summary",prior,
                "clinicalInfo",new ClinicalInfoDTO(500L,"鼻痒","反复鼻痒三天",null,null,null),
                "diagnoses",List.of(new DiagnosisDTO(501L,500L,"J30.4","过敏性鼻炎",DiagnosisStatus.CONFIRMED)),
                "prescriptions",List.of(),"assessment","复诊随访"),"test");
        }
        @GetMapping("/api/v1/encounters/{id}") ApiResponse<?> encounter(@PathVariable("id") long id){return new ApiResponse<>(0,"ok",visit(id),"test");}
        @GetMapping("/api/v1/patients/101") ApiResponse<?> patient(){return new ApiResponse<>(0,"ok",
            new PatientDTO(101L,"MR0001","陈晓宁",Gender.MALE,java.time.LocalDate.of(1998,3,12)),"test");}
        @GetMapping("/api/v1/records/health-profiles/101") ApiResponse<?> profile(){return new ApiResponse<>(0,"ok",health,"test");}
        @GetMapping("/api/v1/patients/102") ApiResponse<?> casePatient(){return new ApiResponse<>(0,"ok",
            new PatientDTO(102L,"MR0002","林晓川",Gender.MALE,java.time.LocalDate.of(1998,3,12)),"test");}
        @GetMapping("/api/v1/records/health-profiles/102") ApiResponse<?> caseProfile(){return new ApiResponse<>(0,"ok",allergy,"test");}
        @GetMapping("/new-case")
        org.springframework.http.ResponseEntity<Void> next(){
            return org.springframework.http.ResponseEntity.status(302)
                .location(java.net.URI.create("/prescription/"+System.currentTimeMillis())).build();
        }
        @GetMapping("/prescription/{id}") @ResponseBody
        org.springframework.http.ResponseEntity<String> index() throws java.io.IOException {
            String html = java.nio.file.Files.readString(WEB.resolve("index.html"));
            String catalog = java.nio.file.Files.readString(java.nio.file.Path.of("../frontend/src/modules/prescription/views/diagnoses.json"));

            return org.springframework.http.ResponseEntity.ok().contentType(org.springframework.http.MediaType.TEXT_HTML)
                .body(html.replace("</head>","<script type=\"application/json\" id=\"rx-training\">"+catalog.replace("<","\\u003c")+"</script></head>"));
        }
    }
    public static void main(String[] args){
        if (!java.nio.file.Files.isRegularFile(WEB.resolve("index.html")))
            throw new IllegalStateException("Run pnpm build in frontend first. Start preview from backend.");
        for (String key: List.of("DB_URL","DB_USERNAME","DB_PASSWORD","AI_API_KEY","AI_MODEL","AI_BASE_URL"))
            if(System.getenv(key)==null || System.getenv(key).isBlank()) throw new IllegalStateException("Missing "+key);
        if (!System.getenv("DB_URL").matches("jdbc:mysql://(127[.]0[.]0[.]1|localhost):[0-9]+/rx_preview([?].*)?"))
            throw new IllegalStateException("Use a dedicated local rx_preview database");
        System.setProperty("rx.adultDemo","true");
        new SpringApplicationBuilder(CloudHospitalApplication.class,ClinicPreview.class)
          .run("--spring.profiles.active=mysql","--server.port="+PORT,"--server.address=127.0.0.1",
            "--spring.web.resources.static-locations="+WEB.toUri(),"--hospital.ai.mode=openai","--rx.training-rules=../database/prescription/training/rules.txt");
    }
}
