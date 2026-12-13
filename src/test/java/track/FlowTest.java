package track;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:testdb")
@AutoConfigureMockMvc
class FlowTest {
    @Autowired MockMvc mvc;
    String auth="/api/auth/", jobs="/api/jobs";
    String a="""
        {"email":"alex@example.org","password":"demo-password-123"}
        """;
    String job="""
        {"company":"Example","role":"Developer","stage":"Applied","applied":"2026-01-01"}
        """;

    MvcResult submit(String url,String json,int code,Cookie... cookies) throws Exception {
        var request=post(url).header("X-Shortlist","1").contentType("application/json").content(json);
        if(cookies.length>0) request.cookie(cookies);
        return mvc.perform(request).andExpect(status().is(code)).andReturn();
    }

    @Test void lifecycle() throws Exception {
        mvc.perform(get(jobs)).andExpect(status().isUnauthorized());
        mvc.perform(post(auth+"register")).andExpect(status().isForbidden());
        var first=submit(auth+"register",a,200).getResponse();
        submit(auth+"register",a,409);
        submit(auth+"login",a.replace("123","456"),401);
        var access=first.getCookie("access");
        var refresh=first.getCookie("refresh");
        org.junit.jupiter.api.Assertions.assertTrue(access.isHttpOnly());
        mvc.perform(get(jobs).cookie(new Cookie("access",access.getValue()+"xyz"))).andExpect(status().isUnauthorized());
        var result=submit(jobs,job,201,access);
        String path=jobs+"/"+com.jayway.jsonpath.JsonPath.<String>read(result.getResponse().getContentAsString(),"$.id");
        var other=submit(auth+"register",a.replace("alex","sam"),200).getResponse().getCookie("access");
        mvc.perform(get(jobs).cookie(other)).andExpect(content().json("[]"));
        mvc.perform(delete(path).cookie(other).header("X-Shortlist","1")).andExpect(status().isNotFound());
        var rotated=submit(auth+"refresh","",200,refresh).getResponse();
        submit(auth+"refresh","",401,refresh);
        mvc.perform(get(jobs).cookie(access)).andExpect(status().isUnauthorized());
        var current=rotated.getCookie("access");
        mvc.perform(put(path).header("X-Shortlist","1").cookie(current).contentType("application/json")
            .content(job.replace("Applied","Offer"))).andExpect(status().isNoContent());
        mvc.perform(get(jobs).cookie(current)).andExpect(jsonPath("$[0].stage").value("Offer"));
        submit(auth+"logout","",204,current,rotated.getCookie("refresh"));
        mvc.perform(get(auth+"me").cookie(current)).andExpect(status().isUnauthorized());
        var login=submit(auth+"login",a,200).getResponse().getCookie("access");
        mvc.perform(delete(path).cookie(login).header("X-Shortlist","1")).andExpect(status().isNoContent());
    }
}
