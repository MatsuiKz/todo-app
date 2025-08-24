package com.example.todo.web;

import com.example.todo.domain.Todo;
import com.example.todo.repo.TodoRepository;
import com.example.todo.web.dto.CreateTodoRequest;
import com.example.todo.web.dto.UpdateTodoRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.*;
import org.springframework.web.bind.annotation.*;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/todos")
public class TodoController {
  private final TodoRepository repo;

  public TodoController(TodoRepository repo) { this.repo = repo; }

  @GetMapping
  public Page<Todo> list(@RequestParam(defaultValue = "0") int page,
                         @RequestParam(defaultValue = "10") int size,
                         @RequestParam(defaultValue = "id,desc") String sort,
                         @RequestParam(required = false) Boolean done) {
    String[] s = sort.split(",");
    Sort sortObj = (s.length > 1 && "asc".equalsIgnoreCase(s[1]))
        ? Sort.by(s[0]).ascending() : Sort.by(s[0]).descending();
    Pageable pageable = PageRequest.of(page, Math.min(size, 100), sortObj);
    return (done != null) ? repo.findByDone(done, pageable) : repo.findAll(pageable);
  }

  @GetMapping("/{id}")
  public Todo get(@PathVariable Long id) {
    return repo.findById(id).orElseThrow(() -> new NoSuchElementException("Todo " + id + " not found"));
  }

  @PostMapping
  public Todo create(@Valid @RequestBody CreateTodoRequest req) {
    Todo t = new Todo();
    t.setTitle(req.getTitle());
    t.setDescription(req.getDescription());
    t.setDueDate(req.getDueDate());
    return repo.save(t);
  }

  @PatchMapping("/{id}")
  public Todo update(@PathVariable Long id, @Valid @RequestBody UpdateTodoRequest req) {
    Todo t = repo.findById(id).orElseThrow(() -> new NoSuchElementException("Todo " + id + " not found"));
    if (req.getTitle() != null) t.setTitle(req.getTitle());
    if (req.getDescription() != null) t.setDescription(req.getDescription());
    if (req.getDueDate() != null) t.setDueDate(req.getDueDate());
    if (req.getDone() != null) t.setDone(req.getDone());
    return repo.save(t);
  }

  @PatchMapping("/{id}/toggle")
  public Todo toggle(@PathVariable Long id) {
    Todo t = repo.findById(id).orElseThrow(() -> new NoSuchElementException("Todo " + id + " not found"));
    t.setDone(!t.isDone());
    return repo.save(t);
  }

  @DeleteMapping("/{id}")
  public void delete(@PathVariable Long id) {
    if (!repo.existsById(id)) throw new NoSuchElementException("Todo " + id + " not found");
    repo.deleteById(id);
  }
}
