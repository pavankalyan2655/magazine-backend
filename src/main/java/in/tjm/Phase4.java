package in.tjm;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

@Data @Document("saved") @CompoundIndex(def="{'userId':1,'jobId':1}",unique=true) class Saved { @Id String id; String userId,jobId; }
interface SavedRepository extends MongoRepository<Saved,String> { List<Saved> findByUserId(String u); Optional<Saved> findByUserIdAndJobId(String u,String j); }

@RestController @RequestMapping("/api") class Phase4Controller {
  private final MongoTemplate mongo; private final JobRepository jobs; private final ReportRepository reports; private final SavedRepository saved;
  Phase4Controller(MongoTemplate m,JobRepository j,ReportRepository r,SavedRepository s){mongo=m;jobs=j;reports=r;saved=s;}
  private ResponseStatusException err(HttpStatus s,String m){ return new ResponseStatusException(s,m); }

  @GetMapping("/jobs/search") List<Job> search(@RequestParam(required=false) String q,@RequestParam(required=false) String category,@RequestParam(required=false) String state,@RequestParam(required=false) String district,
      @RequestParam(required=false) String workType,@RequestParam(defaultValue="0") int page){
    if(category==null||category.isBlank()) throw err(HttpStatus.BAD_REQUEST,"Select a job category");
    if(!Locations.contains(state,district)) throw err(HttpStatus.BAD_REQUEST,"Select a valid state and district");
    List<Criteria> c=new ArrayList<>(List.of(Criteria.where("status").is("OPEN"),Criteria.where("expiresAt").gt(Instant.now())));
    if(q!=null&&!q.isBlank()) c.add(Criteria.where("title").regex(Pattern.quote(q.trim()),"i"));
    if(category!=null&&!category.isBlank()) c.add(Criteria.where("category").is(category));
    if("Telangana".equals(state)) c.add(new Criteria().orOperator(Criteria.where("state").is(state),Criteria.where("state").is(null)));
    else if(state!=null&&!state.isBlank()) c.add(Criteria.where("state").is(state));
    if(district!=null&&!district.isBlank()) c.add(Criteria.where("district").is(district));
    if(workType!=null&&!workType.isBlank()) c.add(Criteria.where("workType").is(workType));
    return mongo.find(new Query(new Criteria().andOperator(c.toArray(new Criteria[0]))).with(Sort.by(Sort.Direction.DESC,"publishedAt")).skip(Math.max(page,0)*24L).limit(24),Job.class);
  }
  @PutMapping("/jobs/{id}") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") Job edit(@PathVariable String id,@RequestBody Job b,Authentication a){
    Job j=jobs.findById(id).orElseThrow(()->err(HttpStatus.NOT_FOUND,"Job not found")); if(!j.getProviderId().equals(a.getName())) throw err(HttpStatus.FORBIDDEN,"Not your job");
    if(b.getTitle()==null||b.getTitle().isBlank()) throw err(HttpStatus.BAD_REQUEST,"Title required");
    if(!Locations.contains(b.getState(),b.getDistrict())) throw err(HttpStatus.BAD_REQUEST,"Select a valid state and district");
    j.setTitle(b.getTitle()); j.setCategory(b.getCategory()); j.setDescription(b.getDescription()); j.setState(b.getState()); j.setDistrict(b.getDistrict()); j.setPaymentType(b.getPaymentType()); j.setWorkType(b.getWorkType());
    j.setBusinessName(b.getBusinessName()); j.setSkills(b.getSkills()); j.setSalaryMin(b.getSalaryMin()); j.setSalaryMax(b.getSalaryMax()); j.setVacancies(b.getVacancies());
    j.setContactVisibility(b.getContactVisibility()); if(b.getContactPhone()!=null&&!b.getContactPhone().isBlank()) j.setContactPhone(b.getContactPhone());
    return jobs.save(j); // status, publishedAt, expiresAt are never editable: expiry is not extended by edits
  }
  @PostMapping("/saved/{jobId}") Map<String,Boolean> toggle(@PathVariable String jobId,Authentication a){
    var e=saved.findByUserIdAndJobId(a.getName(),jobId); if(e.isPresent()){ saved.delete(e.get()); return Map.of("saved",false); }
    Saved s=new Saved(); s.setUserId(a.getName()); s.setJobId(jobId); saved.save(s); return Map.of("saved",true);
  }
  @GetMapping("/saved") List<Job> mySaved(Authentication a){ return jobs.findAllById(saved.findByUserId(a.getName()).stream().map(Saved::getJobId).toList()).stream().filter(j->"OPEN".equals(j.getStatus())).toList(); }

  @GetMapping("/admin/reports") @PreAuthorize("hasRole('ADMIN')") List<Map<String,Object>> reps(){
    return reports.findAll().stream().map(r->{ Job j=jobs.findById(String.valueOf(r.getJobId())).orElse(null); Map<String,Object> m=new HashMap<>(); m.put("id",r.getId()); m.put("jobId",r.getJobId()); m.put("reason",r.getReason());
      m.put("jobTitle",j==null?"(deleted)":j.getTitle()); m.put("jobStatus",j==null?"-":j.getStatus()); return m; }).toList(); }
  @DeleteMapping("/admin/reports/{id}") @PreAuthorize("hasRole('ADMIN')") void dismiss(@PathVariable String id){ reports.deleteById(id); }
  @PutMapping("/admin/jobs/{id}/remove") @PreAuthorize("hasRole('ADMIN')") Job remove(@PathVariable String id){ Job j=jobs.findById(id).orElseThrow(()->err(HttpStatus.NOT_FOUND,"Job not found")); j.setStatus("REMOVED"); return jobs.save(j); }
}
