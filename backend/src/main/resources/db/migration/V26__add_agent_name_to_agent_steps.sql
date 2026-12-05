-- Which agent produced a step: the supervisor or one of its specialists.
ALTER TABLE agent_steps ADD COLUMN agent_name VARCHAR(40) NOT NULL DEFAULT 'supervisor';
