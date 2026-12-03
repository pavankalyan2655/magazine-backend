package in.tjm;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.index.*;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.Instant;
import java.util.List;
class Models {}
@Data @Document("users")
class User { @Id String id; String name; @Indexed(unique=true) String mobile; String email; String state,district;
  @JsonProperty(access=JsonProperty.Access.WRITE_ONLY) String password; String role; }
@Data @Document("jobs")
class Job { @Id String id; @JsonProperty(access=JsonProperty.Access.READ_ONLY) String providerId;
  String title, category, description, state, district, paymentType, workType, businessName;
  String contactVisibility="ON_REQUEST";
  @JsonProperty(access=JsonProperty.Access.WRITE_ONLY) String contactPhone;
  @JsonProperty(access=JsonProperty.Access.READ_ONLY) String status="OPEN";
  List<String> skills; Integer salaryMin, salaryMax, vacancies=1, filledVacancies=0;
  @GeoSpatialIndexed(type=GeoSpatialIndexType.GEO_2DSPHERE) GeoJsonPoint location;
  @JsonProperty(access=JsonProperty.Access.READ_ONLY) Instant publishedAt, expiresAt; }
