-- Ticket queries for any category, on either database (pick the data source at the top of the editor).
-- Ctrl+Enter runs the query under the cursor. IntelliJ then asks for :category: type a category's
-- key or name in single quotes, e.g. 'WORK' or 'Work'.

-- Read-only view: each epic followed by its children
select t.ticket_id, c.category_key || '-' || lpad(t.ticket_number::text, 3, '0') as key, t.type, p.name as parent, t.name, t.status
from tickets t
left join tickets p on t.parent_id = p.ticket_id
join categories c on t.category_id = c.category_id
where upper(:category) in (c.category_key, upper(c.name))
order by coalesce(p.ticket_number, t.ticket_number),  -- group each epic with its children
         t.parent_id nulls first,                     -- the epic itself first in its group
         t.ticket_number;

-- Edit view: plain columns, so IntelliJ lets you edit the results
select t.ticket_id, c.category_key, t.ticket_number, t.type, t.name, t.status
from tickets t
left join tickets p on t.parent_id = p.ticket_id
join categories c on t.category_id = c.category_id
where upper(:category) in (c.category_key, upper(c.name))
order by coalesce(p.ticket_number, t.ticket_number),
         t.parent_id nulls first,
         t.ticket_number;

-- To-Do and In Progress
select t.ticket_id, t.type, t.name, t.status
from tickets t
join categories c on t.category_id = c.category_id
where upper(:category) in (c.category_key, upper(c.name)) and t.status in ('TODO', 'IN_PROGRESS')
order by t.parent_id nulls first,
         t.status,
         t.ticket_number;

-- A ticket's children (asks for :parent_id)
select t.*
from tickets t
where t.parent_id = :parent_id;
