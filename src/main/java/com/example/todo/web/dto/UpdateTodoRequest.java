package com.example.todo.web.dto;

import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public class UpdateTodoRequest {
  @Size(max = 200)
  private String title;

  @Size(max = 2000)
  private String description;

  private LocalDate dueDate;

  private Boolean done;

  public String getTitle() { return title; }
  public void setTitle(String title) { this.title = title; }
  public String getDescription() { return description; }
  public void setDescription(String description) { this.description = description; }
  public LocalDate getDueDate() { return dueDate; }
  public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
  public Boolean getDone() { return done; }
  public void setDone(Boolean done) { this.done = done; }
}
