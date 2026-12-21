-- SwayInk Studio v1.5.0 Migration:
-- 1) Community template classification columns on community_posts
-- 2) Verified remote Public Domain / CC0 template catalog table
-- 3) Public Co-Draw rooms discovery table with expiration & profanity guard

-- 1. Extend community_posts for Community Templates
alter table public.community_posts
    add column if not exists is_template boolean not null default false,
    add column if not exists template_category text,
    add column if not exists template_status text not null default 'none'
        check (template_status in ('none', 'approved', 'community_only')),
    add column if not exists template_reason_tr text;

create index if not exists idx_community_posts_templates
    on public.community_posts (status, is_template, template_category, created_at desc);

-- 2. Remote Public Domain / CC0 Template Catalog
create table if not exists public.template_catalog (
    id text primary key,
    title_tr text not null check (char_length(title_tr) between 1 and 100),
    category text not null check (category in ('anime', 'architecture', 'animals', 'nature', 'mandala', 'objects', 'kawaii', 'guides')),
    tags text[] not null default '{}',
    image_url text not null,
    thumbnail_url text not null,
    license text not null check (char_length(license) between 1 and 40),
    source_name text not null check (char_length(source_name) between 1 and 60),
    width int not null default 1024 check (width between 64 and 4096),
    height int not null default 1024 check (height between 64 and 4096),
    is_active boolean not null default true,
    created_at timestamptz not null default now()
);

create index if not exists idx_template_catalog_active_cat
    on public.template_catalog (is_active, category, created_at desc);

alter table public.template_catalog enable row level security;

drop policy if exists "template_catalog_select_active" on public.template_catalog;
create policy "template_catalog_select_active"
    on public.template_catalog for select
    using (is_active = true);

-- 3. Public Co-Draw Rooms Discovery (managed exclusively via manage-collab-room Edge Function)
create table if not exists public.public_collab_rooms (
    room_code text primary key check (char_length(room_code) between 4 and 20),
    room_name text not null check (char_length(room_name) between 1 and 60),
    host_name text not null check (char_length(host_name) between 1 and 32),
    host_secret_hash text not null check (char_length(host_secret_hash) = 64),
    current_count int not null default 1 check (current_count between 1 and 8),
    max_participants int not null default 4 check (max_participants between 2 and 8),
    has_pin boolean not null default false,
    canvas_width int not null default 1920 check (canvas_width between 64 and 4096),
    canvas_height int not null default 1080 check (canvas_height between 64 and 4096),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '90 seconds')
);

create index if not exists idx_public_collab_rooms_expires
    on public.public_collab_rooms (expires_at desc);

-- Safe public view that never exposes host_secret_hash
create or replace view public.public_collab_rooms_feed as
select
    room_code,
    room_name,
    host_name,
    current_count,
    max_participants,
    has_pin,
    canvas_width,
    canvas_height,
    created_at,
    updated_at,
    expires_at
from public.public_collab_rooms
where expires_at > now()
order by updated_at desc;

alter table public.public_collab_rooms enable row level security;

-- Block direct client reads of host_secret_hash by exposing only the public view;
-- table itself is writable/readable strictly via service_role Edge Function.
drop policy if exists "public_collab_rooms_no_direct_read" on public.public_collab_rooms;

-- 4. Explicit least-privilege table & view privileges
grant usage on schema public to anon, authenticated, service_role;

grant select on public.template_catalog to anon, authenticated;
grant select, insert, update, delete on public.template_catalog to service_role;

revoke all on public.public_collab_rooms from anon, authenticated;
grant select, insert, update, delete on public.public_collab_rooms to service_role;

grant select on public.public_collab_rooms_feed to anon, authenticated, service_role;
