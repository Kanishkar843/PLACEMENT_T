package track;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/jobs")
public class Jobs {
    private final JdbcTemplate db;
    private final Auth auth;
    Jobs(JdbcTemplate db,Auth auth) { this.db=db; this.auth=auth; }

    enum Stage { Applied, Assessment, Interview, Offer, Closed }
    record Input(@NotBlank @Size(max=90) String company,@NotBlank @Size(max=90) String role,
                 @NotNull Stage stage,@NotNull LocalDate applied) {}
    record Job(String id,String company,String role,String stage,LocalDate applied) {}

    @GetMapping
    public List<Job> list(HttpServletRequest req) {
        return db.query("select * from jobs where uid=? order by applied desc,created desc",
            (r,i)->new Job(r.getString("id"),r.getString("company"),r.getString("role_name"),
                r.getString("stage"),r.getObject("applied",LocalDate.class)),auth.require(req).id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,String> create(HttpServletRequest req,@Valid @RequestBody Input job) {
        String id=UUID.randomUUID().toString();
        db.update("insert into jobs(id,uid,company,role_name,stage,applied) values(?,?,?,?,?,?)",
            id,auth.require(req).id(),job.company().strip(),job.role().strip(),job.stage().name(),job.applied());
        return Map.of("id",id);
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void edit(HttpServletRequest req,@PathVariable String id,@Valid @RequestBody Input job) {
        int changed=db.update("update jobs set company=?,role_name=?,stage=?,applied=? where id=? and uid=?",
            job.company().strip(),job.role().strip(),job.stage().name(),job.applied(),id,auth.require(req).id());
        if(changed==0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(HttpServletRequest req,@PathVariable String id) {
        if(db.update("delete from jobs where id=? and uid=?",id,auth.require(req).id())==0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
