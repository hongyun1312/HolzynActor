[Task]
Generate the detailed setting content for [{{field}}] of this project.
[Input]

Project: {{project_name}}
World: {{world_name}}
Existing draft: {{current}}
Uploaded file content: {{files_content}}
[Requirements]
1. The content must {{requirement}}; expand it into concrete detail and never contradict the uploaded file.
2. If an existing draft is given, keep it and extend it; never discard it.
3. Aim for 1000-3000 characters and never exceed 4000; when there is too much material, distil it and cut the redundancy - precise beats long.
[Output]
Output JSON only: { "content": "the detailed setting content for {{field}}" }
