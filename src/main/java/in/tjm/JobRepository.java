package in.tjm;
import org.springframework.data.domain.*;
import org.springframework.data.geo.*;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.time.Instant;
import java.util.List;
interface JobRepository extends MongoRepository<Job,String> {
  Page<Job> findByStatusAndExpiresAtAfter(String s, Instant t, Pageable p);
  Page<Job> findByCategoryAndStatusAndExpiresAtAfter(String c, String s, Instant t, Pageable p);
  Page<Job> findByDistrictAndStatusAndExpiresAtAfter(String d, String s, Instant t, Pageable p);
  List<Job> findByStatusAndLocationNear(String s, Point p, Distance d);
  List<Job> findByStatusAndExpiresAtBefore(String s, Instant t);
  List<Job> findByProviderId(String id);
  long countByStatusAndExpiresAtAfter(String s, Instant t);
  long countByCategoryAndStatusAndExpiresAtAfter(String c, String s, Instant t);
}
interface UserRepository extends MongoRepository<User,String> { java.util.Optional<User> findByMobile(String m); java.util.Optional<User> findByEmailIgnoreCase(String e); long countByRole(String r); long countByRoleIn(java.util.Collection<String> roles); }
