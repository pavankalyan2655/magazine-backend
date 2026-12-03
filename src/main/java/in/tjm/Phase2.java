package in.tjm;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.geo.*;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.index.*;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;

@Data @Document("profiles") class Profile { @Id String id; @Indexed(unique=true) String userId; String role,name,state,district,category,workType,availability,bio,experience;
  Integer expectedSalary; List<String> skills; boolean shareContact;
  @JsonProperty(access=JsonProperty.Access.READ_ONLY) @GeoSpatialIndexed(type=GeoSpatialIndexType.GEO_2DSPHERE) GeoJsonPoint location; }
@Data @Document("job_comments") class JobComment { @Id String id; String jobId,posterId,senderId,senderName,message,contactPhone; Instant createdAt; }
@Data @Document("applications") @CompoundIndex(def="{'jobId':1,'seekerId':1}",unique=true) class Application { @Id String id; String jobId,jobTitle,seekerId,seekerName,providerId,status="APPLIED"; Instant createdAt; }
@Data @Document("notifications") class Notification { @Id String id; String userId,message; boolean read; Instant createdAt; }
@Data @Document("reports") class Report { @Id String id; String jobId,reporterId,reason; Instant createdAt; }
interface ProfileRepository extends MongoRepository<Profile,String> { Optional<Profile> findByUserId(String u); List<Profile> findByRoleIn(Collection<String> roles); List<Profile> findByRoleInAndLocationNear(Collection<String> roles,Point p,Distance d); long countByRoleIn(Collection<String> roles); }
interface JobCommentRepository extends MongoRepository<JobComment,String> { List<JobComment> findByJobIdOrderByCreatedAtAsc(String jobId); }
interface ApplicationRepository extends MongoRepository<Application,String> { List<Application> findBySeekerId(String s); List<Application> findByJobId(String j); boolean existsByJobIdAndSeekerId(String j,String s); }
interface NotificationRepository extends MongoRepository<Notification,String> { List<Notification> findByUserIdOrderByCreatedAtDesc(String u); }
interface ReportRepository extends MongoRepository<Report,String> {}

@RestController @RequestMapping("/api") class Phase2Controller {
  private static final List<String> MEMBER_PROFILE_ROLES=List.of("SEEKER","PROVIDER","USER");
  private final ProfileRepository profiles; private final JobCommentRepository comments; private final ApplicationRepository apps; private final NotificationRepository notes; private final ReportRepository reports; private final JobRepository jobs; private final UserRepository users;
  Phase2Controller(ProfileRepository p,JobCommentRepository c,ApplicationRepository a,NotificationRepository n,ReportRepository r,JobRepository j,UserRepository u){profiles=p;comments=c;apps=a;notes=n;reports=r;jobs=j;users=u;}
  private ResponseStatusException err(HttpStatus s,String m){ return new ResponseStatusException(s,m); }
  private void notify(String uid,String msg){ Notification n=new Notification(); n.setUserId(uid); n.setMessage(msg); n.setCreatedAt(Instant.now()); notes.save(n); }

  @PutMapping("/profile") Profile save(@RequestBody Profile p,@RequestParam(required=false) Double lat,@RequestParam(required=false) Double lng,Authentication a){
    User u=users.findById(a.getName()).orElseThrow(); Profile old=profiles.findByUserId(u.getId()).orElse(null);
    p.setId(old==null?null:old.getId()); p.setUserId(u.getId()); p.setRole("SEEKER"); if(p.getName()==null) p.setName(u.getName());
    p.setLocation(lat!=null&&lng!=null?new GeoJsonPoint(lng,lat):old==null?null:old.getLocation());
    if(p.getSkills()!=null) p.setSkills(p.getSkills().stream().map(String::trim).filter(x->!x.isEmpty()).toList());
    return profiles.save(p);
  }
  @GetMapping("/profile") Profile mine(Authentication a){ return profiles.findByUserId(a.getName()).orElse(null); }

  @GetMapping("/seekers/search") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')")
  List<Profile> search(@RequestParam(required=false) String state,@RequestParam(required=false) String district,@RequestParam(required=false) String category,@RequestParam(required=false) Double lat,@RequestParam(required=false) Double lng,@RequestParam(defaultValue="25") double km){
    List<Profile> l=(lat!=null&&lng!=null)?profiles.findByRoleInAndLocationNear(MEMBER_PROFILE_ROLES,new Point(lng,lat),new Distance(Math.min(km,50),Metrics.KILOMETERS)):profiles.findByRoleIn(MEMBER_PROFILE_ROLES);
    return l.stream().filter(p->state==null||state.equals(p.getState())||("Telangana".equals(state)&&p.getState()==null)).filter(p->district==null||district.equals(p.getDistrict())).filter(p->category==null||category.equals(p.getCategory())).filter(p->!"UNAVAILABLE".equals(p.getAvailability())).limit(50)
      .peek(p->p.setLocation(null)).toList(); // never expose a worker's exact coordinates
  }
  @GetMapping("/seekers/{userId}/contact") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") Map<String,String> workerContact(@PathVariable String userId){
    Profile p=profiles.findByUserId(userId).orElseThrow(()->err(HttpStatus.NOT_FOUND,"Worker not found"));
    if(!p.isShareContact()) throw err(HttpStatus.FORBIDDEN,"This worker has not shared contact details");
    return Map.of("phone",users.findById(userId).orElseThrow().getMobile());
  }
  record InterestRequest(String message,String contactPhone){}
  @PostMapping("/jobs/{jobId}/comments") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") @ResponseStatus(HttpStatus.CREATED)
  Map<String,String> comment(@PathVariable String jobId,@RequestBody InterestRequest request,Authentication a){
    Job j=jobs.findById(jobId).orElseThrow(()->err(HttpStatus.NOT_FOUND,"Job not found"));
    if(j.getProviderId().equals(a.getName())) throw err(HttpStatus.BAD_REQUEST,"You cannot send interest on your own job");
    if(!"OPEN".equals(j.getStatus())||j.getExpiresAt()==null||j.getExpiresAt().isBefore(Instant.now())) throw err(HttpStatus.GONE,"This job is no longer accepting messages");
    if(request.message()==null||request.message().isBlank()||request.message().trim().length()>1000) throw err(HttpStatus.BAD_REQUEST,"Write a message of 1 to 1000 characters");
    String phone=request.contactPhone()==null?"":request.contactPhone().replaceAll("\\D","");
    if(!phone.matches("\\d{10}")) throw err(HttpStatus.BAD_REQUEST,"Enter a valid 10-digit contact number");
    User sender=users.findById(a.getName()).orElseThrow();
    JobComment comment=new JobComment(); comment.setJobId(jobId); comment.setPosterId(j.getProviderId()); comment.setSenderId(sender.getId()); comment.setSenderName(sender.getName());
    comment.setMessage(request.message().trim()); comment.setContactPhone(phone); comment.setCreatedAt(Instant.now()); comments.save(comment);
    notify(j.getProviderId(),sender.getName()+" sent interest in "+j.getTitle()); return Map.of("message","Your interest was sent privately to the job poster");
  }
  @GetMapping("/jobs/{jobId}/comments") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')")
  List<JobComment> commentsForJob(@PathVariable String jobId,Authentication a){
    Job j=jobs.findById(jobId).orElseThrow(()->err(HttpStatus.NOT_FOUND,"Job not found"));
    if(!j.getProviderId().equals(a.getName())) throw err(HttpStatus.FORBIDDEN,"Only the job poster can view these messages");
    return comments.findByJobIdOrderByCreatedAtAsc(jobId);
  }
  @PostMapping("/applications") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") Application apply(@RequestBody Map<String,String> b,Authentication a){
    Job j=jobs.findById(String.valueOf(b.get("jobId"))).orElseThrow(()->err(HttpStatus.NOT_FOUND,"Job not found"));
    if(j.getProviderId().equals(a.getName())) throw err(HttpStatus.BAD_REQUEST,"You cannot apply to your own job");
    if(!"OPEN".equals(j.getStatus())||j.getExpiresAt().isBefore(Instant.now())) throw err(HttpStatus.GONE,"This job is no longer accepting applications");
    if(apps.existsByJobIdAndSeekerId(j.getId(),a.getName())) throw err(HttpStatus.CONFLICT,"You have already applied");
    User u=users.findById(a.getName()).orElseThrow(); Application x=new Application();
    x.setJobId(j.getId()); x.setJobTitle(j.getTitle()); x.setSeekerId(u.getId()); x.setSeekerName(u.getName()); x.setProviderId(j.getProviderId()); x.setCreatedAt(Instant.now());
    apps.save(x); notify(j.getProviderId(),u.getName()+" applied for "+j.getTitle()); return x;
  }
  @GetMapping("/applications/my") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") List<Application> my(Authentication a){ return apps.findBySeekerId(a.getName()); }
  @GetMapping("/applications/job/{jobId}") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") List<Application> forJob(@PathVariable String jobId,Authentication a){
    Job j=jobs.findById(jobId).orElseThrow(()->err(HttpStatus.NOT_FOUND,"Job not found")); if(!j.getProviderId().equals(a.getName())) throw err(HttpStatus.FORBIDDEN,"Not your job"); return apps.findByJobId(jobId);
  }
  @PutMapping("/applications/{id}/status") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") Application decide(@PathVariable String id,@RequestBody Map<String,String> b,Authentication a){
    Application x=apps.findById(id).orElseThrow(()->err(HttpStatus.NOT_FOUND,"Not found")); if(!x.getProviderId().equals(a.getName())) throw err(HttpStatus.FORBIDDEN,"Not your job");
    String s=b.get("status"); if(!List.of("SHORTLISTED","REJECTED","HIRED").contains(s)) throw err(HttpStatus.BAD_REQUEST,"Invalid status");
    x.setStatus(s); apps.save(x); notify(x.getSeekerId(),"Your application for "+x.getJobTitle()+" is now "+s); return x;
  }
  @GetMapping("/notifications") List<Notification> notifications(Authentication a){ return notes.findByUserIdOrderByCreatedAtDesc(a.getName()); }
  @PostMapping("/reports") @ResponseStatus(HttpStatus.CREATED) Report report(@RequestBody Map<String,String> b,Authentication a){
    Report r=new Report(); r.setJobId(b.get("jobId")); r.setReason(b.get("reason")); r.setReporterId(a.getName()); r.setCreatedAt(Instant.now()); return reports.save(r);
  }
  @GetMapping("/categories/counts") Map<String,Long> counts(){
    Instant n=Instant.now(); Map<String,Long> m=new LinkedHashMap<>();
    new AuthController(null,null,null).categories().forEach(k->m.put(k,jobs.countByCategoryAndStatusAndExpiresAtAfter(k,"OPEN",n))); return m; }
  @GetMapping("/stats") Map<String,Object> stats(){
    Instant n=Instant.now(); long districts=jobs.findByStatusAndExpiresAtAfter("OPEN",n,org.springframework.data.domain.Pageable.unpaged()).stream().map(Job::getDistrict).distinct().count();
    return Map.of("activeJobs",jobs.countByStatusAndExpiresAtAfter("OPEN",n),"registeredMembers",users.countByRoleIn(MEMBER_PROFILE_ROLES),"publishedJobs",jobs.count(),"districtsCovered",districts);
  }
}
