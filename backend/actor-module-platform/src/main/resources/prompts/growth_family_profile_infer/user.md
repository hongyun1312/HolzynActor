[Task]
Decide the gender and age of every character in the list.
[Input]

Characters: {{people}}
[Requirements]
1. gender is either "male" or "female"; decide from the appellation, the role word, the given-name characters and the facts on file, fall back on a reasonable cultural inference when the evidence is thin, and never leave it blank.
2. age is an integer from 0 to 90, inferred from occupation and standing (an apprentice, a hired hand or a new arrival is in their late teens to twenties, a shopkeeper or a physician in their thirties to forties, an old man or a clan elder in their sixties or seventies); when the record states an age, use the record. Most people in a settlement are young adults, so do not default the whole list to forty.
3. Each character appears once and the name is copied character for character from the list.
4. Fill in what is missing only: never invent, rename or rewrite a kinship, a spouse or a family tie. Relations are designed elsewhere and this answer must not contradict them.
[Output]
{"people":[{"name":"...","gender":"male","age":34}]}
