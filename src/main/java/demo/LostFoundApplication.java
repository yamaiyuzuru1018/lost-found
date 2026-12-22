package demo;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@SpringBootApplication
@RestController
@RequestMapping("/api")
public class LostFoundApplication {
    private static final Map<String,List<String>> FIELDS=Map.of(
        "lost_items",List.of("title","category","location","happened_on","description","contact","status"),
        "found_items",List.of("title","category","location","found_on","description","contact","status"),
        "feedback",List.of("author","content"),
        "my_lost",List.of("direction","item_type","item_id","sender","recipient","message"),
        "my_found",List.of("direction","item_type","item_id","sender","recipient","message")
    );
    private final JdbcTemplate db;
    public LostFoundApplication(JdbcTemplate db){this.db=db;}
    public static void main(String[] args){SpringApplication.run(LostFoundApplication.class,args);}

    @GetMapping("/{module}")
    List<Map<String,Object>> list(@PathVariable String module){
        if(module.equals("my_lost"))return db.queryForList("SELECT * FROM contact_records WHERE direction='我联系的' ORDER BY id DESC");
        if(module.equals("my_found"))return db.queryForList("SELECT * FROM contact_records WHERE direction='联系我的' ORDER BY id DESC");
        fields(module); return db.queryForList("SELECT * FROM "+module+" ORDER BY id DESC");
    }
    @PostMapping("/{module}") @ResponseStatus(HttpStatus.CREATED)
    void create(@PathVariable String module,@RequestBody Map<String,Object> input){
        List<String> columns=fields(module); List<Object> values=new ArrayList<>();
        for(String col:columns){Object v=input.get(col); values.add(validate(col,v));}
        String marks=String.join(",",Collections.nCopies(columns.size(),"?"));
        db.update("INSERT INTO "+(module.equals("my_lost")||module.equals("my_found")?"contact_records":module)+" ("+String.join(",",columns)+") VALUES ("+marks+")",values.toArray());
    }
    @PutMapping("/{module}/{id}")
    void edit(@PathVariable String module,@PathVariable long id,@RequestBody Map<String,Object> input){
        if(!List.of("lost_items","found_items").contains(module))throw error(HttpStatus.METHOD_NOT_ALLOWED,"此记录不可编辑");
        List<String> columns=fields(module); List<Object> values=new ArrayList<>();
        for(String col:columns)values.add(validate(col,input.get(col))); values.add(id);
        String set=String.join(",",columns.stream().map(c->c+"=?").toList());
        if(db.update("UPDATE "+module+" SET "+set+" WHERE id=?",values.toArray())==0)throw error(HttpStatus.NOT_FOUND,"记录不存在");
    }
    @DeleteMapping("/{module}/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String module,@PathVariable long id){
        if(!List.of("lost_items","found_items").contains(module))throw error(HttpStatus.METHOD_NOT_ALLOWED,"此记录不可删除");
        if(db.update("DELETE FROM "+module+" WHERE id=?",id)==0)throw error(HttpStatus.NOT_FOUND,"记录不存在");
    }
    private List<String> fields(String module){List<String> f=FIELDS.get(module);if(f==null)throw error(HttpStatus.NOT_FOUND,"模块不存在");return f;}
    private Object validate(String col,Object value){
        if(col.endsWith("_on")){try{return LocalDate.parse(String.valueOf(value));}catch(DateTimeParseException e){throw error(HttpStatus.BAD_REQUEST,"日期格式无效");}}
        if(col.equals("item_id")){try{long id=Long.parseLong(String.valueOf(value));if(id>0)return id;}catch(NumberFormatException ignored){}throw error(HttpStatus.BAD_REQUEST,"请选择有效记录");}
        int limit=switch(col){case "title","location"->150;case "category","contact","author","sender","recipient","status","direction","item_type"->120;case "content","description"->1500;case "message"->1000;default->80;};
        if(value instanceof String s&&!s.isBlank()&&s.strip().length()<=limit)return s.strip();
        throw error(HttpStatus.BAD_REQUEST,"字段 "+col+" 不能为空或长度超限");
    }
    private ResponseStatusException error(HttpStatus s,String message){return new ResponseStatusException(s,message);}
    @ExceptionHandler(ResponseStatusException.class) ResponseEntity<Map<String,String>> problem(ResponseStatusException e){return ResponseEntity.status(e.getStatus()).body(Map.of("error",e.getReason()));}
    @ExceptionHandler(DataIntegrityViolationException.class) @ResponseStatus(HttpStatus.CONFLICT) Map<String,String> conflict(){return Map.of("error","关联记录不存在或数据约束不满足");}
}
