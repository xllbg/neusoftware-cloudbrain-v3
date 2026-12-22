package com.neuedu.cloudhospital.modules.prescription.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;
import com.neuedu.cloudhospital.modules.prescription.entity.RxRows.*;
import com.neuedu.cloudhospital.shared.dto.*;

@Mapper
public interface RxMapper {
    String DRUG = "select id,drug_code,name,specification,unit,ingredient,source_version from rx_drug where enabled ";
    String HEADER = "select id,encounter_id,doctor_id,diagnosis_id,status,version,confirmed_at from rx_prescription ";
    String DX = "select id,encounter_id,diagnosis_code,diagnosis_name,status from rx_diagnosis where status='CONFIRMED' ";

    @Select(DRUG + "and (drug_code=#{q} or locate(#{q},name)>0 or locate(#{q},ingredient)>0 or locate(#{q},specification)>0) order by id limit 50")
    List<Drug> search(String q);

    @Insert("""
        insert into rx_drug(drug_code,name,specification,unit,ingredient,source_version)
        values(#{code},#{name},#{spec},#{unit},#{ingredient},#{source})
        on duplicate key update drug_code=drug_code
        """)
    void cacheProduct(@Param("code") String code,@Param("name") String name,@Param("spec") String spec,
                      @Param("unit") String unit,@Param("ingredient") String ingredient,@Param("source") String source);
    @Select("<script>"+DRUG+" and drug_code in <foreach collection='codes' item='code' open='(' separator=',' close=')'>#{code}</foreach> order by id</script>")
    List<Drug> byCodes(@Param("codes") List<String> codes);
    @Select("""
        select ingredient,source_version from rx_drug where id=#{id} and enabled
        union all
        select ingredient,source_version from rx_ingredient_edge where drug_id=#{id}
        """)
    List<Ingredient> ingredients(long id);
    @Select(DRUG+"and (binary drug_code=#{label} or binary name=#{label}) order by id")
    List<Drug> allergyProducts(String label);
    @Select("""
        select exists(select 1 from rx_drug d where d.enabled and (binary d.ingredient=#{label}
          or exists(select 1 from rx_ingredient_edge e where e.drug_id=d.id and binary e.ingredient=#{label})))
        """)
    boolean knownIngredient(String label);
    @Insert("insert into rx_revision(prescription_id,version,snapshot) values(#{id},#{version},#{snapshot})")
    void append(@Param("id") long id,@Param("version") int version,@Param("snapshot") String snapshot);
    @Select("select snapshot from rx_revision where prescription_id=#{id} order by version desc")
    List<String> revisions(long id);
    @Select(DRUG + "and id=#{id}") Drug drug(long id);
    @Select(DRUG + "and (drug_code=#{value} or name=#{value}) limit 2") List<Drug> exact(String value);
    @Select(DRUG + "and id in (select drug_id from rx_indication where diagnosis_code=#{code} and allowed) order by id")
    List<Drug> candidates(String code);
    @Select("select alias_name from rx_diagnosis_alias where diagnosis_id=#{diagnosisId}")
    String diagnosisAlias(long diagnosisId);

    @Insert("insert into rx_diagnosis_alias(diagnosis_id,alias_name) values(#{diagnosisId},#{alias}) "
            + "on duplicate key update alias_name=alias_name")
    void rememberDiagnosisAlias(@Param("diagnosisId") long diagnosisId,@Param("alias") String alias);
    @Select("select if(allowed,'PASS','BLOCK'),reason from rx_indication where diagnosis_code=#{code} and drug_id=#{drug}")
    Rule indication(@Param("code") String code, @Param("drug") long drug);
    @Select("select risk,reason from rx_interaction where drug_a_id=#{a} and drug_b_id=#{b}")
    Rule pair(@Param("a") long a, @Param("b") long b);

    @Select(DX+"and encounter_id=#{visit} order by id") List<DiagnosisDTO> diagnoses(long visit);
    @Select(DX+"and id=#{id} and encounter_id=#{visit}")
    DiagnosisDTO diagnosis(@Param("id") long id, @Param("visit") long visit);
    @Insert("""
        insert into rx_diagnosis(encounter_id,doctor_id,diagnosis_code,diagnosis_name,status)
        values(#{visit},#{doctor},#{code},#{name},'CONFIRMED')
        """)
    @Options(useGeneratedKeys=true,keyProperty="key.id")
    void insertDiagnosis(@Param("key") Key key, @Param("visit") long visit, @Param("doctor") long doctor,
                         @Param("code") String code, @Param("name") String name);

    @Select(HEADER+"where id=#{id}") Header header(long id);
    @Select(HEADER+"where encounter_id=#{visit} order by id") List<Header> headers(long visit);
    @Select("select exists(select 1 from rx_prescription where encounter_id=#{visit} and status='DRAFT')")
    boolean drafts(long visit);
    @Select("select drug_id,drug_name,dosage,frequency,route,duration,quantity,unit from rx_item where prescription_id=#{id} order by id")
    List<PrescriptionItemDTO> items(long id);
    @Insert("insert into rx_prescription(encounter_id,doctor_id,diagnosis_id) values(#{visit},#{doctor},#{dx})")
    @Options(useGeneratedKeys=true,keyProperty="key.id")
    void draft(@Param("key") Key key, @Param("visit") long visit, @Param("doctor") long doctor, @Param("dx") long dx);
    @Delete("delete from rx_item where prescription_id=#{id}") void removeItems(long id);
    @Insert("""
        insert into rx_item(prescription_id,drug_id,drug_name,dosage,frequency,route,duration,quantity,unit)
        values(#{id},#{i.drugId},#{i.drugName},#{i.dosage},#{i.frequency},#{i.route},#{i.duration},#{i.quantity},#{i.unit})
        """)
    void add(@Param("id") long id, @Param("i") PrescriptionItemDTO item);
    @Update("update rx_prescription set version=version+1 where id=#{id} and version=#{version} and status='DRAFT'")
    int bump(@Param("id") long id,@Param("version") int version);
    @Update("""
        update rx_prescription set status='CONFIRMED',version=version+1,confirmed_at=#{time}
        where id=#{id} and version=#{version} and status='DRAFT'
        """)
    int confirm(@Param("id") long id,@Param("version") int version,@Param("time") java.time.LocalDateTime time);
    @Insert("insert into rx_safety_check(prescription_id,version,risk,findings) values(#{id},#{version},#{risk},#{findings})")
    void audit(@Param("id") long id,@Param("version") int version,@Param("risk") String risk,@Param("findings") String findings);
    @Select("select risk from rx_safety_check where prescription_id=#{id} and version=#{version} order by id desc limit 1")
    String latestAuditRisk(@Param("id") long id,@Param("version") int version);
    @Select("select cast(findings as char) from rx_safety_check where prescription_id=#{id} and version=#{version} order by id desc limit 1")
    String latestAuditFindings(@Param("id") long id,@Param("version") int version);
}
