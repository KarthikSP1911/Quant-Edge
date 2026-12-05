-- Which attachments a research run was given. The supervisor's delegation tools only accept
-- attachment ids linked here, so a tool argument can never reach another run's (or user's) file.
CREATE TABLE agent_run_attachments (
    agent_run_id UUID NOT NULL REFERENCES agent_runs(id) ON DELETE CASCADE,
    attachment_id UUID NOT NULL REFERENCES attachments(id) ON DELETE CASCADE,
    PRIMARY KEY (agent_run_id, attachment_id)
);

CREATE INDEX idx_agent_run_attachments_attachment_id ON agent_run_attachments(attachment_id);
