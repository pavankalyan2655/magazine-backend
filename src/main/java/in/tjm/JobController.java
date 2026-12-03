package in.tjm;
import org.springframework.data.domain.*;
import org.springframework.data.geo.*;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@RestController @RequestMapping("/api/jobs")
class JobController {
  private final JobRepository repo; private final UserRepository users;
  private final Map<String,List<Long>> reveals = new ConcurrentHashMap<>();
  JobController(JobRepository r, UserRepository u){repo=r;users=u;}

  @PostMapping @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") @ResponseStatus(HttpStatus.CREATED)
  Job create(@RequestBody Job j, Authentication a, @RequestParam(required=false) Double lat, @RequestParam(required=false) Double lng){
    if(j.getTitle()==null||j.getTitle().isBlank()||j.getCategory()==null||!Locations.contains(j.getState(),j.getDistrict())) throw bad("title, category, valid state and district required");
    j.setId(null); j.setProviderId(a.getName()); j.setStatus("OPEN"); j.setFilledVacancies(0);
    Instant now=Instant.now(); j.setPublishedAt(now); j.setExpiresAt(now.plus(30,ChronoUnit.DAYS)); // backend-enforced 30 days
    if(lat!=null&&lng!=null) j.setLocation(new GeoJsonPoint(lng,lat));
    return repo.save(j);
  }
  @GetMapping Page<Job> list(@RequestParam(required=false) String category,@RequestParam(required=false) String district,
      @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="12") int size){
    Pageable p=PageRequest.of(page,Math.min(size,50),Sort.by("publishedAt").descending()); Instant n=Instant.now();
    if(category!=null) return repo.findByCategoryAndStatusAndExpiresAtAfter(category,"OPEN",n,p);
    if(district!=null) return repo.findByDistrictAndStatusAndExpiresAtAfter(district,"OPEN",n,p);
    return repo.findByStatusAndExpiresAtAfter("OPEN",n,p);
  }
  @GetMapping("/category/{c}") Page<Job> byCategory(@PathVariable String c,@RequestParam(defaultValue="0") int page){ return list(c,null,page,12); }
  @GetMapping("/nearby") List<Job> nearby(@RequestParam double lat,@RequestParam double lng,@RequestParam(defaultValue="10") double km){
    if(km>50) km=50; Instant n=Instant.now();
    return repo.findByStatusAndLocationNear("OPEN",new Point(lng,lat),new Distance(km,Metrics.KILOMETERS)).stream().filter(j->j.getExpiresAt().isAfter(n)).toList();
  }
  @GetMapping("/{id}") Job get(@PathVariable String id){ return find(id); }

  // Phone is never in listing/detail responses; only here, authenticated + rate limited
  @GetMapping("/{id}/contact") Map<String,String> contact(@PathVariable String id,Authentication a){
    Job j=find(id);
    if(!"OPEN".equals(j.getStatus())||j.getExpiresAt().isBefore(Instant.now())) throw new ResponseStatusException(HttpStatus.GONE,"Job is no longer active");
    if("PRIVATE".equals(j.getContactVisibility())||j.getContactPhone()==null) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Employer has not shared contact details");
    List<Long> h=reveals.computeIfAbsent(a.getName(),k->new ArrayList<>()); long now=System.currentTimeMillis();
    synchronized(h){ h.removeIf(t->now-t>3600_000); if(h.size()>=20) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Too many reveals, try later"); h.add(now); }
    return Map.of("phone",j.getContactPhone());
  }
  @PutMapping("/{id}/status") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')")
  Job status(@PathVariable String id,@RequestBody Map<String,String> b,Authentication a){
    Job j=find(id); if(!j.getProviderId().equals(a.getName())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    String s=b.get("status"); if(!"FILLED".equals(s)&&!"CLOSED".equals(s)) throw bad("status must be FILLED or CLOSED");
    j.setStatus(s); return repo.save(j);
  }
  @DeleteMapping("/{id}") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") void delete(@PathVariable String id,Authentication a){
    Job j=find(id); if(!j.getProviderId().equals(a.getName())) throw new ResponseStatusException(HttpStatus.FORBIDDEN); repo.delete(j);
  }
  @GetMapping("/mine") @PreAuthorize("hasAnyRole('SEEKER','PROVIDER','USER')") List<Job> mine(Authentication a){ return repo.findByProviderId(a.getName()); }

  @Scheduled(fixedRate=600_000) void expire(){
    repo.findByStatusAndExpiresAtBefore("OPEN",Instant.now()).forEach(j->{ j.setStatus("EXPIRED"); repo.save(j); });
  }
  private Job find(String id){ return repo.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Job not found")); }
  private ResponseStatusException bad(String m){ return new ResponseStatusException(HttpStatus.BAD_REQUEST,m); }
}
